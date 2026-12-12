package org.techkinglabs.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import org.techkinglabs.entity.DailyEntry;
import org.techkinglabs.exception.GoalNotFoundException;
import org.techkinglabs.exception.ResourceNotFoundException;
import org.techkinglabs.repository.DailyEntryRepository;
import org.springframework.stereotype.Service;
import org.techkinglabs.repository.GoalRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.techkinglabs.dto.EntryTotalsResponse;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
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

    public DailyEntryService(DailyEntryRepository dailyEntryRepository, @Autowired GoalRepository goalRepository, Clock clock, TargetHistoryService targetHistoryService) {
        this.dailyEntryRepository = dailyEntryRepository;
        this.goalRepository = goalRepository;
        this.clock = clock;
        this.targetHistoryService = targetHistoryService;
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
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if (goalId != null) predicates.add(cb.equal(root.get("goalId"), goalId));
            if (dateFrom != null) predicates.add(cb.greaterThanOrEqualTo(root.get("entryDate"), dateFrom));
            if (dateTo != null) predicates.add(cb.lessThanOrEqualTo(root.get("entryDate"), dateTo));
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        return dailyEntryRepository.findAll(spec, PageRequest.of(page, size, sort));
    }

    @Transactional(readOnly = true)
    public List<EntryTotalsResponse> getTotalsByGoal(LocalDate weekFrom) {
        return dailyEntryRepository.findTotalsByGoal(weekFrom, LocalDate.now(clock));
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
        if (entry.getEntryDate().isAfter(LocalDate.now(clock))) {
            throw new IllegalArgumentException("Entry date must not be in the future");
        }
        Long goalId = entry.getGoalId();
        checkIfGoalExists(goalId);
        BigDecimal effectiveTarget = targetHistoryService.getEffectiveTarget(goalId, entry.getEntryDate());
        entry.setTargetValue(effectiveTarget);

        return dailyEntryRepository.save(entry);
    }

    @Transactional
    public void deleteDailyEntry(Long id) {
        DailyEntry entry = dailyEntryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Daily entry not found with id: " + id));

        dailyEntryRepository.delete(entry);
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
        DailyEntry existing = dailyEntryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Daily entry not found with id: " + id));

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
        existing.setEntryDate(updates.getEntryDate());
        existing.setActualValue(updates.getActualValue());
        existing.setNote(updates.getNote());
        existing.setTargetValue(
                targetHistoryService.getEffectiveTarget(existing.getGoalId(), updates.getEntryDate()));

        return dailyEntryRepository.save(existing);
    }
}
