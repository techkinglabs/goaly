package org.techkinglabs.service;

import org.techkinglabs.entity.Goal;
import org.techkinglabs.entity.TargetHistory;
import org.techkinglabs.repository.GoalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GoalServiceTest {

    @Mock
    private GoalRepository goalRepository;

    @Mock
    private DailyEntryService dailyEntryService;

    @Mock
    private TargetHistoryService targetHistoryService;

    @Mock
    private ActivityMappingService activityMappingService;

    @Mock
    private TagService tagService;

    @Mock
    private Clock clock;

    @InjectMocks
    private GoalService goalService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(clock.getZone()).thenReturn(ZoneId.of("UTC"));
        when(clock.instant()).thenReturn(Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void testCreateGoalWithInitialTarget() {
        Goal goal = new Goal();
        goal.setName("Run 5km");
        goal.setUnit("km");

        when(goalRepository.save(any(Goal.class))).thenAnswer(invocation -> {
            Goal g = invocation.getArgument(0);
            if (g.getId() == null) {
                g.setId(1L);
            }
            return g;
        });

        Goal result = goalService.createGoal(goal, BigDecimal.valueOf(5), org.techkinglabs.model.Period.DAY);

        assertNotNull(result);
        assertEquals(1L, result.getId());
        verify(goalRepository).save(goal);
        verify(targetHistoryService).addTargetHistory(eq(1L), any(java.time.LocalDate.class), any(), eq(BigDecimal.valueOf(5)), eq(org.techkinglabs.model.Period.DAY));
    }

    @Test
    void testCreateGoalWeeklyInitialTargetCoversWholeCurrentWeek() {
        // Clock fixed to Wed 2026-01-07 → current week starts Mon 2026-01-05.
        // Regression: previously validFrom was set to "today", so any entries
        // logged earlier in the week got target=0 and the chart rendered flat
        // zero. See the "I added 6 entries this week, chart shows nothing" bug.
        when(clock.instant()).thenReturn(Instant.parse("2026-01-07T12:00:00Z"));
        when(goalRepository.save(any(Goal.class))).thenAnswer(invocation -> {
            Goal g = invocation.getArgument(0);
            if (g.getId() == null) g.setId(2L);
            return g;
        });

        goalService.createGoal(new Goal(), BigDecimal.valueOf(70), org.techkinglabs.model.Period.WEEK);

        verify(targetHistoryService).addTargetHistory(
                eq(2L),
                eq(java.time.LocalDate.of(2026, 1, 5)),
                eq(null),
                eq(BigDecimal.valueOf(70)),
                eq(org.techkinglabs.model.Period.WEEK));
    }

    @Test
    void testGetGoalById() {
        Long id = 1L;
        Goal goal = new Goal();
        goal.setId(id);
        goal.setName("Sleep at 23:00");

        when(goalRepository.findById(id)).thenReturn(Optional.of(goal));

        Optional<Goal> result = goalService.getGoalById(id);

        assertTrue(result.isPresent());
        assertEquals(goal, result.get());
        verify(goalRepository).findById(id);
    }

    @Test
    void testUpdateGoal() {
        Long goalId = 1L;
        Goal goal = new Goal();
        goal.setId(goalId);
        goal.setName("Sleep at 23:00");
        when(goalRepository.save(any(Goal.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Goal result = goalService.updateGoal(goal);

        assertEquals(goal, result);
        verify(goalRepository, org.mockito.Mockito.atLeastOnce()).save(goal);
    }

    @Test
    void testDeleteGoal() {
        Long id = 1L;
        Goal goal = new Goal();
        goal.setId(id);
        goal.setName("Sleep at 23:00");
        when(goalRepository.findById(id)).thenReturn(Optional.of(goal));

        goalService.deleteGoal(id);

        verify(goalRepository).findById(id);
        verify(activityMappingService).deleteMappingsForGoal(id);
        verify(dailyEntryService).deleteDailyEntriesByGoalId(id);
        verify(targetHistoryService).deleteAllTargetHistoryByGoalId(id);
        verify(goalRepository).delete(goal);
    }

    @Test
    void testDeleteGoalThrowsWhenGoalNotFound() {
        Long id = 999L;
        when(goalRepository.findById(id)).thenReturn(Optional.empty());

        assertThrows(org.techkinglabs.exception.ResourceNotFoundException.class,
                () -> goalService.deleteGoal(id));
        verify(goalRepository).findById(id);
        verify(dailyEntryService, never()).deleteDailyEntriesByGoalId(anyLong());
        verify(goalRepository, never()).delete(any());
    }

    @Test
    void testGetGoalsFiltersByDerivedActive() {
        // Clock is fixed at 2026-01-01 in setUp.
        Goal covering = new Goal(); covering.setId(1L); covering.setActive(true);
        Goal expired = new Goal(); expired.setId(2L); expired.setActive(true);
        Goal manualOff = new Goal(); manualOff.setId(3L); manualOff.setActive(false);
        when(goalRepository.findAll()).thenReturn(List.of(covering, expired, manualOff));

        TargetHistory open = new TargetHistory();
        open.setValidFrom(java.time.LocalDate.of(2025, 12, 1));
        TargetHistory ended = new TargetHistory();
        ended.setValidFrom(java.time.LocalDate.of(2025, 11, 1));
        ended.setValidTo(java.time.LocalDate.of(2025, 12, 31));
        when(targetHistoryService.getTargetHistoryByGoalIds(List.of(1L, 2L, 3L)))
                .thenReturn(Map.of(1L, List.of(open), 2L, List.of(ended), 3L, List.of(open)));

        assertEquals(List.of(covering), goalService.getGoals(true));
        assertEquals(List.of(expired, manualOff), goalService.getGoals(false));
        assertEquals(3, goalService.getGoals(null).size());
    }

    @Test
    void updateGoalWithNullTagIdsLeavesTagsUnchanged() {
        Goal goal = new Goal();
        goal.setId(1L);
        when(goalRepository.save(any(Goal.class))).thenAnswer(inv -> inv.getArgument(0));

        goalService.updateGoal(goal, null);

        verify(tagService, never()).assignTags(anyLong(), any());
    }

    @Test
    void updateGoalWithEmptyTagIdsClearsTags() {
        Goal goal = new Goal();
        goal.setId(1L);
        when(goalRepository.save(any(Goal.class))).thenAnswer(inv -> inv.getArgument(0));

        goalService.updateGoal(goal, List.of());

        verify(tagService).assignTags(1L, List.of());
    }

    @Test
    void createGoalWithUnknownTagRejectedBeforeSavingGoal() {
        org.mockito.Mockito.doThrow(new IllegalArgumentException("unknown tag"))
                .when(tagService).validateTagIdsExist(List.of(99L));

        assertThrows(IllegalArgumentException.class, () -> goalService.createGoal(
                new Goal(), BigDecimal.TEN, org.techkinglabs.model.Period.WEEK, List.of(99L)));
        verify(goalRepository, never()).save(any());
    }

    @Test
    void deleteGoalCleansTagAssignments() {
        Goal goal = new Goal();
        goal.setId(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(goal));

        goalService.deleteGoal(1L);

        verify(tagService).deleteAssignmentsForGoal(1L);
    }

    @Test
    void testCreateWeekendGoalOnWeekdayStartsMondaySoItIsActiveToday() {
        // Clock Wed 2026-01-07: a WEEKEND goal must not wait for
        // Saturday — validFrom is Monday 2026-01-05, so the goal is
        // active today and weekday entries snapshot the target (the
        // chart denominator still accrues Sat-Sun only).
        when(clock.instant()).thenReturn(Instant.parse("2026-01-07T12:00:00Z"));
        when(goalRepository.save(any(Goal.class))).thenAnswer(invocation -> {
            Goal g = invocation.getArgument(0);
            if (g.getId() == null) g.setId(3L);
            return g;
        });

        goalService.createGoal(new Goal(), BigDecimal.valueOf(20), org.techkinglabs.model.Period.WEEKEND);

        verify(targetHistoryService).addTargetHistory(
                eq(3L),
                eq(java.time.LocalDate.of(2026, 1, 5)),
                eq(null),
                eq(BigDecimal.valueOf(20)),
                eq(org.techkinglabs.model.Period.WEEKEND));
    }

    @Test
    void testStartOfCurrentPeriodWeekendAndWorkweekAlwaysMonday() {
        // Mon 2026-01-05 .. Sun 2026-01-11: both WEEKEND (created
        // Mon-Fri, Sat or Sun) and WORKWEEK start on that Monday.
        java.time.LocalDate monday = java.time.LocalDate.of(2026, 1, 5);
        for (int d = 0; d < 7; d++) {
            java.time.LocalDate day = monday.plusDays(d);
            assertEquals(monday,
                    GoalService.startOfCurrentPeriod(org.techkinglabs.model.Period.WEEKEND, day),
                    "WEEKEND on " + day);
            assertEquals(monday,
                    GoalService.startOfCurrentPeriod(org.techkinglabs.model.Period.WORKWEEK, day),
                    "WORKWEEK on " + day);
            assertEquals(monday,
                    GoalService.startOfCurrentPeriod(org.techkinglabs.model.Period.WEEK, day),
                    "WEEK on " + day);
        }
    }
}
