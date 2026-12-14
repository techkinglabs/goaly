package org.techkinglabs.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.techkinglabs.entity.TargetHistory;
import org.techkinglabs.exception.GoalNotFoundException;
import org.techkinglabs.exception.ResourceNotFoundException;
import org.techkinglabs.model.Period;
import org.techkinglabs.repository.DailyEntryRepository;
import org.techkinglabs.repository.GoalRepository;
import org.techkinglabs.repository.TargetHistoryRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class TargetHistoryService {

    private final TargetHistoryRepository targetHistoryRepository;
    private final GoalRepository goalRepository;
    private final DailyEntryRepository dailyEntryRepository;

    public TargetHistoryService(TargetHistoryRepository targetHistoryRepository, GoalRepository goalRepository,
                                DailyEntryRepository dailyEntryRepository) {
        this.targetHistoryRepository = targetHistoryRepository;
        this.goalRepository = goalRepository;
        this.dailyEntryRepository = dailyEntryRepository;
    }

    @Transactional(readOnly = true)
    public List<TargetHistory> getTargetHistory(Long goalId) {
        return targetHistoryRepository.findByGoalIdOrderByValidFromAsc(goalId);
    }

    @Transactional(readOnly = true)
    public Map<Long, List<TargetHistory>> getTargetHistoryByGoalIds(List<Long> goalIds) {
        if (goalIds == null || goalIds.isEmpty()) {
            return Map.of();
        }
        List<TargetHistory> histories = targetHistoryRepository.findByGoalIdInOrderByGoalIdAscValidFromAsc(goalIds);
        return histories.stream().collect(Collectors.groupingBy(TargetHistory::getGoalId));
    }

    @Transactional
    public TargetHistory addTargetHistory(Long goalId, LocalDate validFrom, LocalDate validTo, BigDecimal value, Period period) {
        return addTargetHistory(goalId, validFrom, validTo, value, period, null);
    }

    /**
     * Adds a target history record. {@code relinkPrevious} (null = true,
     * the historical behaviour) ends or shortens the previous record so
     * it stops the day before this one starts; it never extends the
     * previous record over an explicit pause gap. With
     * {@code relinkPrevious=false} the previous
     * record keeps its explicit {@code validTo}, so a gap between the
     * two is a deliberate pause; an open-ended or overlapping previous
     * record is rejected instead of being silently rewritten. The new
     * record's own explicit {@code validTo} is respected and must not
     * overlap the next record; a null {@code validTo} before an existing
     * next record is capped the day before it starts (only the last
     * record may be open-ended). Adding at an existing {@code validFrom}
     * edits that record in place, as before.
     */
    @Transactional
    public TargetHistory addTargetHistory(Long goalId, LocalDate validFrom, LocalDate validTo, BigDecimal value, Period period, Boolean relinkPrevious) {
        validateTargetValue(value);
        goalRepository.findById(goalId).orElseThrow(() -> new GoalNotFoundException(goalId));
        if (validTo != null && validTo.isBefore(validFrom)) {
            throw new IllegalArgumentException("validTo must not be before validFrom");
        }
        List<TargetHistory> histories = targetHistoryRepository.findByGoalIdOrderByValidFromAsc(goalId);
        TargetHistory sameStart = histories.stream()
                .filter(h -> h.getValidFrom().isEqual(validFrom)).findFirst().orElse(null);
        TargetHistory history = sameStart != null ? sameStart : new TargetHistory();
        // On edit-in-place a null validTo keeps the stored end date.
        LocalDate effectiveValidTo = (sameStart != null && validTo == null) ? history.getValidTo() : validTo;
        LocalDate resolvedValidTo = validateAndResolve(goalId, histories, history, validFrom, effectiveValidTo, relinkPrevious);
        history.setGoalId(goalId);
        history.setValidFrom(validFrom);
        history.setValidTo(resolvedValidTo);
        history.setTargetValue(value);
        history.setPeriod(period);
        TargetHistory saved = targetHistoryRepository.save(history);
        healNullSnapshots(goalId, histories, saved);
        return saved;
    }

    @Transactional
    public TargetHistory updateTargetHistory(Long goalId, Long historyId, LocalDate validFrom, LocalDate validTo, BigDecimal value, Period period) {
        return updateTargetHistory(goalId, historyId, validFrom, validTo, value, period, null);
    }

    /**
     * Updates a target history record. The explicit {@code validTo} is
     * respected (null = open-ended, capped before a next record); it is
     * no longer overwritten by a blanket relink. Overlaps on both sides
     * are rejected. {@code relinkPrevious} (null = true) ends or
     * shortens the previous record so it stops the day before this one
     * starts, but never extends it over an explicit pause gap, so
     * editing a target that follows a pause cannot silently erase the
     * pause. Pass false to also reject an open-ended or overlapping
     * previous record instead of shortening it.
     */
    @Transactional
    public TargetHistory updateTargetHistory(Long goalId, Long historyId, LocalDate validFrom, LocalDate validTo, BigDecimal value, Period period, Boolean relinkPrevious) {
        validateTargetValue(value);
        TargetHistory history = targetHistoryRepository.findById(historyId)
                .orElseThrow(() -> new ResourceNotFoundException("Target history not found with id: " + historyId));
        if (!goalId.equals(history.getGoalId())) {
            throw new ResourceNotFoundException("Target history not found with id: " + historyId);
        }
        if (validTo != null && validTo.isBefore(validFrom)) {
            throw new IllegalArgumentException("validTo must not be before validFrom");
        }
        List<TargetHistory> histories = targetHistoryRepository.findByGoalIdOrderByValidFromAsc(goalId);
        LocalDate resolvedValidTo = validateAndResolve(goalId, histories, history, validFrom, validTo, relinkPrevious);
        history.setValidFrom(validFrom);
        history.setValidTo(resolvedValidTo);
        history.setTargetValue(value);
        history.setPeriod(period);
        TargetHistory saved = targetHistoryRepository.save(history);
        healNullSnapshots(goalId, histories, saved);
        return saved;
    }

    /**
     * Service-level mirror of the DTO rules (positive, at most 2 decimal
     * places ignoring trailing zeros), so internal callers such as goal
     * creation cannot bypass them. IllegalArgumentException maps to 400.
     */
    private static void validateTargetValue(BigDecimal value) {
        if (value == null || value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Target value must be positive");
        }
        if (!org.techkinglabs.validation.MaxDecimalPlacesValidator.hasAtMostDecimalPlaces(value, 2)) {
            throw new IllegalArgumentException("Target value must have at most 2 decimal places");
        }
    }

    /**
     * Fills in entry snapshots that are still null now that a target
     * covers their date. A null snapshot means the target was unknown
     * when the entry was logged (a pause), not that it was zero, so
     * completing it is not rewriting history. Non-null snapshots are
     * never touched here, even if the target is later edited, and
     * deleting a target does not null them.
     */
    private void healNullSnapshots(Long goalId, List<TargetHistory> histories, TargetHistory saved) {
        List<TargetHistory> effective = new ArrayList<>(histories);
        if (effective.stream().noneMatch(h -> h == saved
                || (saved.getId() != null && saved.getId().equals(h.getId())))) {
            effective.add(saved);
        }
        dailyEntryRepository.findByGoalIdAndTargetValueIsNull(goalId).forEach(entry ->
                TargetHistory.effectiveOn(effective, entry.getEntryDate())
                        .ifPresent(target -> {
                            entry.setTargetValue(target.getTargetValue());
                            dailyEntryRepository.save(entry);
                        }));
    }

    /**
     * Validates {@code validFrom}/{@code validTo} against the neighbours
     * of {@code self} (excluded by identity/id), applies the relink
     * choice to the previous record, and returns the validTo to store.
     */
    private LocalDate validateAndResolve(Long goalId, List<TargetHistory> histories, TargetHistory self,
                                         LocalDate validFrom, LocalDate validTo, Boolean relinkPrevious) {
        TargetHistory previous = null;
        TargetHistory next = null;
        for (TargetHistory h : histories) {
            if (h == self || (self.getId() != null && self.getId().equals(h.getId()))) {
                continue;
            }
            if (h.getValidFrom().isEqual(validFrom)) {
                throw new IllegalArgumentException("validFrom " + validFrom + " overlaps an existing target history on goal " + goalId);
            }
            if (h.getValidFrom().isBefore(validFrom)) {
                if (previous == null || h.getValidFrom().isAfter(previous.getValidFrom())) {
                    previous = h;
                }
            } else if (next == null || h.getValidFrom().isBefore(next.getValidFrom())) {
                next = h;
            }
        }
        boolean relink = relinkPrevious == null || relinkPrevious;
        if (previous != null && !relink
                && (previous.getValidTo() == null || !previous.getValidTo().isBefore(validFrom))) {
            throw new IllegalArgumentException("Previous target history starting " + previous.getValidFrom()
                    + " is open-ended or overlaps " + validFrom
                    + "; set its validTo before " + validFrom + " or enable relinkPrevious");
        }
        LocalDate resolved = validTo;
        if (next != null) {
            if (validTo != null && !validTo.isBefore(next.getValidFrom())) {
                throw new IllegalArgumentException("validTo " + validTo + " overlaps with target history starting on " + next.getValidFrom());
            }
            if (validTo == null) {
                // Only the last record may be open-ended.
                resolved = next.getValidFrom().minusDays(1);
            }
        }
        if (previous != null && relink
                && (previous.getValidTo() == null || !previous.getValidTo().isBefore(validFrom))) {
            // Relink only ends/shortens the previous record. An explicit
            // validTo before validFrom-1 is a deliberate pause gap and
            // must survive even a default-relink edit of the next record.
            previous.setValidTo(validFrom.minusDays(1));
            targetHistoryRepository.save(previous);
        }
        return resolved;
    }

    /**
     * Deletes a target history record and leaves a gap: neighbours are
     * not relinked, so the deleted period becomes a pause with no
     * effective target. This is deliberate — silently extending the
     * previous target over the deleted period would rewrite history.
     * Entry snapshots are left as they are: deleting a target does
     * not null them.
     */
    @Transactional
    public void deleteTargetHistory(Long goalId, Long historyId) {
        TargetHistory history = targetHistoryRepository.findById(historyId)
                .orElseThrow(() -> new ResourceNotFoundException("Target history not found with id: " + historyId));
        if (!goalId.equals(history.getGoalId())) {
            throw new ResourceNotFoundException("Target history not found with id: " + historyId);
        }
        targetHistoryRepository.delete(history);
    }

    /**
     * Target effective on {@code date}, or null when no record covers
     * the date (before the first target, during a pause gap, or after
     * the last target ended). Callers store null as the entry snapshot;
     * percentages are simply not computed for such entries.
     */
    @Transactional(readOnly = true)
    public BigDecimal getEffectiveTarget(Long goalId, LocalDate date) {
        return TargetHistory.effectiveOn(
                        targetHistoryRepository.findByGoalIdOrderByValidFromAsc(goalId), date)
                .map(TargetHistory::getTargetValue)
                .orElse(null);
    }

    @Transactional
    public void deleteAllTargetHistoryByGoalId(Long id) {
        targetHistoryRepository.deleteByGoalId(id);
    }
}