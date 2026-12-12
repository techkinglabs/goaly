package org.techkinglabs.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import org.techkinglabs.entity.DailyEntry;
import org.techkinglabs.exception.GoalNotFoundException;
import org.techkinglabs.exception.ResourceNotFoundException;
import org.techkinglabs.repository.DailyEntryRepository;
import org.springframework.stereotype.Service;
import org.techkinglabs.repository.GoalRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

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

    @Transactional(readOnly = true)
    public List<DailyEntry> getEntriesByGoalId(Long goalId) {
        return dailyEntryRepository.findByGoalIdOrderByEntryDate(goalId);
    }

    @Transactional(readOnly = true)
    public List<DailyEntry> getAllEntries() {
        return dailyEntryRepository.findAll();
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

        // If the date is being moved, ensure no other entry already occupies it.
        if (!updates.getEntryDate().equals(existing.getEntryDate())) {
            dailyEntryRepository.findByGoalIdAndEntryDate(existing.getGoalId(), updates.getEntryDate())
                    .filter(other -> !other.getId().equals(id))
                    .ifPresent(other -> {
                        throw new IllegalArgumentException(
                                "An entry already exists for goal " + existing.getGoalId()
                                        + " on " + updates.getEntryDate());
                    });
        }

        existing.setEntryDate(updates.getEntryDate());
        existing.setActualValue(updates.getActualValue());
        existing.setNote(updates.getNote());
        existing.setTargetValue(
                targetHistoryService.getEffectiveTarget(existing.getGoalId(), updates.getEntryDate()));

        return dailyEntryRepository.save(existing);
    }
}
