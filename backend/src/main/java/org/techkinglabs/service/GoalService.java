package org.techkinglabs.service;

import org.springframework.transaction.annotation.Transactional;
import org.techkinglabs.entity.Goal;
import org.techkinglabs.entity.TargetHistory;
import org.techkinglabs.exception.GoalNotFoundException;
import org.techkinglabs.model.Period;
import org.techkinglabs.repository.GoalRepository;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class GoalService {

    private final GoalRepository goalRepository;
    private final DailyEntryService dailyEntryService;
    private final TargetHistoryService targetHistoryService;
    private final ActivityMappingService activityMappingService;
    private final Clock clock;

    public GoalService(GoalRepository goalRepository, DailyEntryService dailyEntryService, TargetHistoryService targetHistoryService, ActivityMappingService activityMappingService, Clock clock) {
        this.goalRepository = goalRepository;
        this.dailyEntryService = dailyEntryService;
        this.targetHistoryService = targetHistoryService;
        this.activityMappingService = activityMappingService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Goal> getGoals(Boolean active) {
        List<Goal> goals = goalRepository.findAll();
        if (active == null) {
            return goals;
        }
        // Filter by derived active (manual flag AND target covering
        // today), matching GoalResponse.active.
        Map<Long, List<TargetHistory>> histories =
                targetHistoryService.getTargetHistoryByGoalIds(goals.stream().map(Goal::getId).toList());
        LocalDate today = LocalDate.now(clock);
        return goals.stream()
                .filter(g -> (g.isActive()
                        && TargetHistoryService.coversDate(histories.get(g.getId()), today)) == active)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<Goal> getGoalById(Long id) {
        return goalRepository.findById(id);
    }

    @Transactional
    public Goal createGoal(Goal goal, BigDecimal initialTargetValue, Period initialPeriod) {
        Goal saved = goalRepository.save(goal);
        // Initial target is mandatory (validated on the request), so the
        // goal always starts with a target history entry.
        targetHistoryService.addTargetHistory(
                saved.getId(),
                startOfCurrentPeriod(initialPeriod, LocalDate.now(clock)),
                null,
                initialTargetValue,
                initialPeriod
        );
        return saved;
    }

    /**
     * Returns the first day of the {@code period} containing {@code today}.
     * Used as the {@code validFrom} of a freshly seeded target history so that
     * any entries the user already logged earlier in the same period (e.g.
     * Monday–Friday of the current week) are credited against the new target.
     * Without this, {@code getEffectiveTarget(date)} returns 0 for those days
     * and the chart renders as flat zero.
     */
    static LocalDate startOfCurrentPeriod(Period period, LocalDate today) {
        return switch (period) {
            case DAY -> today;
            case WEEK, WORKWEEK -> today.with(java.time.DayOfWeek.MONDAY);
            case WEEKEND -> today.with(java.time.DayOfWeek.SATURDAY);
            case MONTH -> today.withDayOfMonth(1);
            case YEAR -> today.withDayOfYear(1);
        };
    }

    @Transactional
    public Goal updateGoal(Goal goal) {
        return goalRepository.save(goal);
    }

    @Transactional
    public void deleteGoal(Long id) {
        Goal goal = goalRepository.findById(id)
                .orElseThrow(() -> new GoalNotFoundException(id));

        // Mappings first: they own generated entries in other goals
        // (when this goal is the source) and reference this goal.
        activityMappingService.deleteMappingsForGoal(id);
        dailyEntryService.deleteDailyEntriesByGoalId(id);
        targetHistoryService.deleteAllTargetHistoryByGoalId(id);

        goalRepository.delete(goal);
    }

    @Transactional(readOnly = true)
    public List<Goal> getAllGoals() {
        return goalRepository.findAll();
    }
}
