package org.techkinglabs.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.techkinglabs.entity.TargetHistory;
import org.techkinglabs.exception.GoalNotFoundException;
import org.techkinglabs.exception.ResourceNotFoundException;
import org.techkinglabs.model.Period;
import org.techkinglabs.repository.GoalRepository;
import org.techkinglabs.repository.TargetHistoryRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class TargetHistoryService {

    private final TargetHistoryRepository targetHistoryRepository;
    private final GoalRepository goalRepository;

    public TargetHistoryService(TargetHistoryRepository targetHistoryRepository, GoalRepository goalRepository) {
        this.targetHistoryRepository = targetHistoryRepository;
        this.goalRepository = goalRepository;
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
     * the historical behaviour) ends the previous record the day before
     * this one starts. With {@code relinkPrevious=false} the previous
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
        return targetHistoryRepository.save(history);
    }

    @Transactional
    public TargetHistory updateTargetHistory(Long goalId, Long historyId, LocalDate validFrom, LocalDate validTo, BigDecimal value, Period period) {
        return updateTargetHistory(goalId, historyId, validFrom, validTo, value, period, null);
    }

    /**
     * Updates a target history record. The explicit {@code validTo} is
     * respected (null = open-ended, capped before a next record); it is
     * no longer overwritten by a blanket relink. Overlaps on both sides
     * are rejected. {@code relinkPrevious} (null = true) ends the
     * previous record the day before this one starts; pass false to
     * preserve a pause gap before this record.
     */
    @Transactional
    public TargetHistory updateTargetHistory(Long goalId, Long historyId, LocalDate validFrom, LocalDate validTo, BigDecimal value, Period period, Boolean relinkPrevious) {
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
        return targetHistoryRepository.save(history);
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
        if (previous != null && relink) {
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

    @Transactional(readOnly = true)
    /**
     * Target effective on {@code date}, or null when no record covers
     * the date (before the first target, during a pause gap, or after
     * the last target ended). Callers store null as the entry snapshot;
     * percentages are simply not computed for such entries.
     */
    public BigDecimal getEffectiveTarget(Long goalId, LocalDate date) {
        return targetHistoryRepository
                .findFirstByGoalIdAndValidFromLessThanEqualOrderByValidFromDesc(goalId, date)
                .filter(h -> h.getValidTo() == null || !h.getValidTo().isBefore(date))
                .map(TargetHistory::getTargetValue)
                .orElse(null);
    }

    /** True when some record covers {@code date} (validFrom <= date <= validTo). */
    public static boolean coversDate(List<TargetHistory> histories, LocalDate date) {
        if (histories == null) {
            return false;
        }
        return histories.stream().anyMatch(h -> !h.getValidFrom().isAfter(date)
                && (h.getValidTo() == null || !h.getValidTo().isBefore(date)));
    }

    @Transactional
    public void deleteAllTargetHistoryByGoalId(Long id) {
        targetHistoryRepository.deleteByGoalId(id);
    }
}