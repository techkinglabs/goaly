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
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class GoalService {

    private final GoalRepository goalRepository;
    private final DailyEntryService dailyEntryService;
    private final TargetHistoryService targetHistoryService;
    private final ActivityMappingService activityMappingService;
    private final TagService tagService;
    private final Clock clock;

    public GoalService(GoalRepository goalRepository, DailyEntryService dailyEntryService, TargetHistoryService targetHistoryService, ActivityMappingService activityMappingService, TagService tagService, Clock clock) {
        this.goalRepository = goalRepository;
        this.dailyEntryService = dailyEntryService;
        this.targetHistoryService = targetHistoryService;
        this.activityMappingService = activityMappingService;
        this.tagService = tagService;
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
                .filter(g -> g.isEffectivelyActive(histories.get(g.getId()), today) == active)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<Goal> getGoalById(Long id) {
        return goalRepository.findById(id);
    }

    @Transactional
    public Goal createGoal(Goal goal, BigDecimal initialTargetValue, Period initialPeriod) {
        return createGoal(goal, initialTargetValue, initialPeriod, null);
    }

    @Transactional
    public Goal createGoal(Goal goal, BigDecimal initialTargetValue, Period initialPeriod,
                           Collection<Long> tagIds) {
        // Validate first: an unknown tag id must not leave a goal behind.
        tagService.validateTagIdsExist(tagIds);
        Goal saved = goalRepository.save(goal);
        if (tagIds != null && !tagIds.isEmpty()) {
            tagService.assignTags(saved.getId(), tagIds);
        }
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
     * Without this, {@code getEffectiveTarget(date)} returns null for those
     * days and the chart denominator contributes zero for them.
     *
     * <p>WEEKEND deliberately also starts on Monday, not the coming
     * Saturday: a weekend goal created Mon-Fri must already be active
     * today (a future validFrom would read as paused/inactive), weekday
     * entries get a target snapshot and count toward the percent
     * numerator, and the chart denominator still only accrues on
     * Sat-Sun. Created Sat/Sun, Monday is the start of the current week
     * containing that weekend, so the rule is the same every day.
     */
    static LocalDate startOfCurrentPeriod(Period period, LocalDate today) {
        return switch (period) {
            case DAY -> today;
            case WEEK, WORKWEEK, WEEKEND -> today.with(java.time.DayOfWeek.MONDAY);
            case MONTH -> today.withDayOfMonth(1);
            case YEAR -> today.withDayOfYear(1);
        };
    }

    @Transactional
    public Goal updateGoal(Goal goal) {
        return goalRepository.save(goal);
    }

    /**
     * {@code tagIds} null leaves the goal's tags unchanged; an empty
     * collection clears them; otherwise the set is replaced whole.
     */
    @Transactional
    public Goal updateGoal(Goal goal, Collection<Long> tagIds) {
        tagService.validateTagIdsExist(tagIds);
        Goal saved = goalRepository.save(goal);
        if (tagIds != null) {
            tagService.assignTags(saved.getId(), tagIds);
        }
        return saved;
    }

    @Transactional
    public void deleteGoal(Long id) {
        Goal goal = goalRepository.findById(id)
                .orElseThrow(() -> new GoalNotFoundException(id));

        // Mappings first: they own generated entries in other goals
        // (when this goal is the source) and reference this goal.
        activityMappingService.deleteMappingsForGoal(id);
        tagService.deleteAssignmentsForGoal(id);
        dailyEntryService.deleteDailyEntriesByGoalId(id);
        targetHistoryService.deleteAllTargetHistoryByGoalId(id);

        goalRepository.delete(goal);
    }

    @Transactional(readOnly = true)
    public List<Goal> getAllGoals() {
        return goalRepository.findAll();
    }
}
