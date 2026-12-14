package org.techkinglabs.service;

import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.techkinglabs.dto.EntryTotalsResponse;
import org.techkinglabs.entity.DailyEntry;
import org.techkinglabs.exception.GoalNotFoundException;
import org.techkinglabs.exception.ResourceNotFoundException;
import org.techkinglabs.repository.DailyEntryRepository;
import org.techkinglabs.repository.GoalRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Service
public class DailyEntryService {

    private final DailyEntryRepository dailyEntryRepository;
    private final GoalRepository goalRepository;
    private final Clock clock;
    private final TargetHistoryService targetHistoryService;
    private final ActivityMappingService activityMappingService;

    public DailyEntryService(DailyEntryRepository dailyEntryRepository, GoalRepository goalRepository, Clock clock, TargetHistoryService targetHistoryService, ActivityMappingService activityMappingService) {
        this.dailyEntryRepository = dailyEntryRepository;
        this.goalRepository = goalRepository;
        this.clock = clock;
        this.targetHistoryService = targetHistoryService;
        this.activityMappingService = activityMappingService;
    }

    private static final Set<String> SORTABLE_FIELDS =
            Set.of("entryDate", "actualValue", "targetValue", "goalId");
    private static final int MAX_PAGE_SIZE = 100;

    /**
     * One page of entries. The client asks only for the page it shows;
     * filters and sorting happen in the database.
     */
    @Transactional(readOnly = true)
    public Page<DailyEntry> getEntriesPage(Long goalId, LocalDate dateFrom, LocalDate dateTo,
                                           int page, int size, String sortField, boolean ascending) {
        if (page < 0) {
            throw new IllegalArgumentException("Page must not be negative");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Page size must be between 1 and " + MAX_PAGE_SIZE);
        }
        if (!SORTABLE_FIELDS.contains(sortField)) {
            throw new IllegalArgumentException("Cannot sort entries by " + sortField);
        }
        if (dateFrom != null && dateTo != null && dateFrom.isAfter(dateTo)) {
            throw new IllegalArgumentException("dateFrom must not be after dateTo");
        }
        Sort sort = Sort.by(ascending ? Sort.Direction.ASC : Sort.Direction.DESC, sortField)
                .and(Sort.by(Sort.Direction.DESC, "id"));
        // Predicates only for present filters: a ":param IS NULL OR ..."
        // JPQL pattern makes PostgreSQL fail to infer the type of a null
        // parameter (SQLState 42P18).
        Specification<DailyEntry> spec = (root, query, cb) -> {
            var predicates = new ArrayList<Predicate>();
            if (goalId != null) predicates.add(cb.equal(root.get("goalId"), goalId));
            if (dateFrom != null) predicates.add(cb.greaterThanOrEqualTo(root.get("entryDate"), dateFrom));
            if (dateTo != null) predicates.add(cb.lessThanOrEqualTo(root.get("entryDate"), dateTo));
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return dailyEntryRepository.findAll(spec, PageRequest.of(page, size, sort));
    }

    @Transactional(readOnly = true)
    public List<EntryTotalsResponse> getTotalsByGoal(LocalDate weekFrom) {
        // weekFrom is the Monday of the current week (client-computed);
        // anything else would silently produce a wrong "this week" sum.
        if (weekFrom == null) {
            throw new IllegalArgumentException("weekFrom is required");
        }
        if (weekFrom.getDayOfWeek() != java.time.DayOfWeek.MONDAY) {
            throw new IllegalArgumentException("weekFrom must be a Monday");
        }
        LocalDate today = LocalDate.now(clock);
        if (weekFrom.isAfter(today)) {
            throw new IllegalArgumentException("weekFrom must not be in the future");
        }
        return dailyEntryRepository.findTotalsByGoal(weekFrom, today);
    }

    @Transactional(readOnly = true)
    public BigDecimal getSummary(Long goalId, LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("from must not be after to");
        }
        return dailyEntryRepository.sumActualValue(goalId, from, to);
    }

    @Transactional(readOnly = true)
    public Optional<DailyEntry> getEntryById(Long id) {
        return dailyEntryRepository.findById(id);
    }

    @Transactional
    public DailyEntry createDailyEntry(DailyEntry entry) {
        return createDailyEntry(entry, null);
    }

    @Transactional
    public DailyEntry createDailyEntry(DailyEntry entry, Boolean countTowardTarget) {
        if (entry.getEntryDate().isAfter(LocalDate.now(clock))) {
            throw new IllegalArgumentException("Entry date must not be in the future");
        }
        Long goalId = entry.getGoalId();
        checkIfGoalExists(goalId);
        BigDecimal effectiveTarget = targetHistoryService.getEffectiveTarget(goalId, entry.getEntryDate());
        entry.setTargetValue(effectiveTarget);
        // Projection links are server-side only. The persisted
        // count-toward-target choice is resolved by the projection
        // below from the explicit request value, never taken as-is
        // from the incoming entity.
        entry.setSourceEntryId(null);
        entry.setActivityMappingId(null);
        entry.setCountTowardTarget(null);

        DailyEntry saved = dailyEntryRepository.save(entry);
        // Same transaction: if the entry cannot be projected (missing
        // input metric), the whole create rolls back.
        activityMappingService.onEntryCreated(saved, countTowardTarget);
        return saved;
    }

    @Transactional
    public void deleteDailyEntry(Long id) {
        DailyEntry entry = dailyEntryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Daily entry not found with id: " + id));
        rejectGenerated(entry, "deleted");

        activityMappingService.onEntryDeleted(entry);
        dailyEntryRepository.delete(entry);
    }

    private void rejectGenerated(DailyEntry entry, String action) {
        if (entry.isGenerated()) {
            throw new IllegalArgumentException(
                    "This entry was calculated from another goal and cannot be " + action
                            + " directly; edit the source entry instead");
        }
    }

    private void checkIfGoalExists(Long goalId) {
        goalRepository.findById(goalId)
                .orElseThrow(() -> new GoalNotFoundException(goalId));
    }

    @Transactional
    public void deleteDailyEntriesByGoalId(Long id) {
        dailyEntryRepository.deleteByGoalId(id);
    }

    @Transactional
    public DailyEntry updateDailyEntry(Long id, DailyEntry updates) {
        return updateDailyEntry(id, updates, null);
    }

    @Transactional
    public DailyEntry updateDailyEntry(Long id, DailyEntry updates, Boolean countTowardTarget) {
        DailyEntry existing = dailyEntryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Daily entry not found with id: " + id));
        rejectGenerated(existing, "edited");

        LocalDate today = LocalDate.now(clock);
        if (updates.getEntryDate().isAfter(today)) {
            throw new IllegalArgumentException("Entry date must not be in the future");
        }

        // Entries belong to a specific goal — refuse to relocate.
        if (!Objects.equals(updates.getGoalId(), existing.getGoalId())) {
            throw new IllegalArgumentException("Cannot change goal of an existing entry");
        }
        checkIfGoalExists(existing.getGoalId());

        // Multiple entries per goal and day are allowed (the chart sums
        // them), so moving an entry onto an occupied date is fine.
        // The target snapshot is recalculated only when the date changes:
        // a value/note edit must not rewrite the snapshot taken when the
        // entry was logged (a null pause snapshot stays null), while a
        // move to another date snapshots that date's effective target
        // (null when the new date is in a pause).
        boolean dateChanged = !existing.getEntryDate().equals(updates.getEntryDate());
        existing.setEntryDate(updates.getEntryDate());
        existing.setActualValue(updates.getActualValue());
        existing.setNote(updates.getNote());
        if (dateChanged) {
            existing.setTargetValue(
                    targetHistoryService.getEffectiveTarget(existing.getGoalId(), updates.getEntryDate()));
        }

        DailyEntry saved = dailyEntryRepository.save(existing);
        // Same transaction: a projection failure (missing input metric)
        // rolls the update back too.
        activityMappingService.onEntryUpdated(saved, countTowardTarget);
        return saved;
    }
}
