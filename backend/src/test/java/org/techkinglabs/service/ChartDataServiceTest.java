package org.techkinglabs.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.techkinglabs.dto.ChartDataPoint;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.json.JsonMapper;
import org.techkinglabs.dto.DailyEntryChartView;
import org.techkinglabs.dto.GoalChartView;
import org.techkinglabs.entity.Goal;
import org.techkinglabs.entity.TargetHistory;
import org.techkinglabs.model.Period;
import org.techkinglabs.repository.DailyEntryRepository;
import org.techkinglabs.repository.GoalRepository;
import org.techkinglabs.repository.TargetHistoryRepository;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChartDataServiceTest {

    @Mock
    private DailyEntryRepository dailyEntryRepository;

    @Mock
    private GoalRepository goalRepository;

    @Mock
    private TargetHistoryRepository targetHistoryRepository;

    @Mock
    private Clock clock;

    @InjectMocks
    private ChartDataService chartDataService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    /** Converts per-goal views to all-goals grid rows for mocking. */
    private List<GoalChartView> goalViews(long goalId, List<DailyEntryChartView> views) {
        return views.stream()
                .map(v -> new GoalChartView(goalId, v.entryDate(), v.actualValue()))
                .toList();
    }

    @SafeVarargs
    private List<GoalChartView> merge(List<GoalChartView>... lists) {
        return java.util.Arrays.stream(lists).flatMap(List::stream).toList();
    }

    private DailyEntryChartView view(LocalDate date, double actual) {
        return new DailyEntryChartView(date, BigDecimal.valueOf(actual));
    }

    private Goal goal(Long id) {
        Goal g = new Goal();
        g.setId(id);
        g.setName("Goal " + id);
        g.setUnit("pages");
        return g;
    }

    private TargetHistory history(Long goalId, LocalDate from, BigDecimal target, Period period) {
        TargetHistory h = new TargetHistory();
        h.setGoalId(goalId);
        h.setValidFrom(from);
        h.setValidTo(null);
        h.setTargetValue(target);
        h.setPeriod(period);
        return h;
    }

    private TargetHistory historyWithTo(LocalDate from, LocalDate to, BigDecimal target) {
        TargetHistory h = new TargetHistory();
        h.setGoalId(1L);
        h.setValidFrom(from);
        h.setValidTo(to);
        h.setTargetValue(target);
        h.setPeriod(Period.WEEK);
        return h;
    }


    private TargetHistory historyRange(LocalDate from, LocalDate to, BigDecimal target, Period period) {
        TargetHistory h = history(1L, from, target, period);
        h.setValidTo(to);
        return h;
    }

    /** Single-goal series with the given range/window mocked end to end. */
    private List<ChartDataPoint> singleGoalSeries(String range, LocalDate from, LocalDate to,
                                                  List<DailyEntryChartView> views,
                                                  List<TargetHistory> histories) {
        mockClock(to);
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, from, to)).thenReturn(views);
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(from);
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(histories);
        return chartDataService.getChartDataForGoal(goal(1L), range, to);
    }

    private List<DailyEntryChartView> dailyViews(LocalDate from, double... actuals) {
        List<DailyEntryChartView> views = new ArrayList<>();
        for (int i = 0; i < actuals.length; i++) {
            views.add(view(from.plusDays(i), actuals[i]));
        }
        return views;
    }

    private void mockClock(LocalDate fixed) {
        when(clock.getZone()).thenReturn(ZoneId.of("UTC"));
        when(clock.instant()).thenReturn(fixed.atStartOfDay(ZoneId.of("UTC")).toInstant());
    }

    @Test
    void testWeeklyBucketsStartOnMonday() {
        LocalDate monday = LocalDate.of(2026, 1, 5);
        LocalDate sunday = monday.plusDays(6);
        mockClock(monday);
        // The "week" range now extends to end-of-week so the chart shows all 7
        // days even on Monday — the SQL generator returns one bucket per day.
        List<DailyEntryChartView> weekViews = new ArrayList<>();
        for (int d = 0; d < 7; d++) {
            weekViews.add(view(monday.plusDays(d), d == 0 ? 5 : 0));
        }
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, monday, sunday))
                .thenReturn(weekViews);
        Goal g = goal(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                history(1L, LocalDate.of(2025, 12, 29), BigDecimal.valueOf(10), Period.WEEK)
        ));
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(monday);

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "week", monday);

        assertEquals(7, series.size());
        assertEquals(monday.toString(), series.getFirst().label());
        assertEquals(sunday.toString(), series.getLast().label());
        assertEquals(DayOfWeek.MONDAY, LocalDate.parse(series.getFirst().label()).getDayOfWeek());
        assertEquals(DayOfWeek.SUNDAY, LocalDate.parse(series.getLast().label()).getDayOfWeek());
    }

    @Test
    void testDailyRangeFiltersBoundaries() {
        LocalDate anchor = LocalDate.of(2026, 2, 10);
        mockClock(anchor);
        when(goalRepository.findAll()).thenReturn(List.of(goal(1L)));
        LocalDate from = anchor.minusDays(6); // Feb 4
        List<DailyEntryChartView> views = new ArrayList<>();
        for (int d = 0; d <= 6; d++) {
            LocalDate date = from.plusDays(d);
            double actual = (date.equals(from) || date.equals(anchor)) ? 5.0 : 0.0;
            views.add(view(date, actual));
        }
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, from, anchor))
                .thenReturn(views);
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L))
                .thenReturn(List.of(history(1L, LocalDate.of(2026, 1, 1), BigDecimal.valueOf(10), Period.WEEK)));

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(goal(1L), "7d", anchor);

        assertEquals(7, series.size());
    }

    @Test
    void testCumulativePercentNotClippedAbove100() {
        LocalDate tuesday = LocalDate.of(2026, 3, 3);
        mockClock(tuesday);
        LocalDate firstEntryDate = LocalDate.of(2026, 3, 2);
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, firstEntryDate, tuesday))
                .thenReturn(List.of(
                        view(LocalDate.of(2026, 3, 2), 6), // Monday
                        view(tuesday, 6)                     // Tuesday, same week
                ));
        Goal g = goal(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                history(1L, LocalDate.of(2026, 2, 23), BigDecimal.valueOf(10), Period.WEEK)
        ));
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(firstEntryDate);

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "all", tuesday);

        assertFalse(series.isEmpty());
        // Proportional denominator: 2 days of a WEEK 10 target = 20/7,
        // so 12 actual is 420% (not clipped at 100).
        assertEquals(20.0 / 7, series.getLast().windowTargets().get(1L), 0.0001);
        double cumulative = series.getLast().totals().get(1L);
        assertEquals(420.0, cumulative, 0.0001);
    }

    @Test
    void testPerEntryPercentage() {
        LocalDate date = LocalDate.of(2026, 3, 1);
        mockClock(date);
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, date, date))
                .thenReturn(List.of(view(date, 5)));
        Goal g = goal(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                history(1L, LocalDate.of(2026, 2, 22), BigDecimal.valueOf(10), Period.WEEK)
        ));
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(date);

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "all", date);

        assertFalse(series.isEmpty());
        // One day of a WEEK 10 target: denominator 10/7, 5 actual = 350%.
        assertEquals(350.0, series.getLast().goals().get(1L), 0.0001);
    }

    @Test
    void testCumulativeTotalUsesPeriodTargetNotFixedGoalTarget() {
        LocalDate week1Mon = LocalDate.of(2026, 3, 2);   // Monday
        LocalDate week2Mon = week1Mon.plusWeeks(1);       // Monday
        Goal g = goal(1L);
        mockClock(week2Mon);
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, week1Mon, week2Mon))
                .thenReturn(List.of(
                        view(week1Mon, 5),
                        view(week1Mon.plusDays(1), 0),
                        view(week1Mon.plusDays(2), 0),
                        view(week1Mon.plusDays(3), 0),
                        view(week1Mon.plusDays(4), 0),
                        view(week1Mon.plusDays(5), 0),
                        view(week1Mon.plusDays(6), 0),
                        view(week2Mon, 5)
                ));
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                history(1L, LocalDate.of(2026, 2, 23), BigDecimal.valueOf(10), Period.WEEK)
        ));
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(week1Mon);

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "all", week2Mon);

        // "all" generates daily buckets from first entry (Mar 2) to anchor (Mar 9) = 8 days.
        assertEquals(8, series.size());
        // windowTarget = 8 days * (WEEK 10 / 7) = 80/7. On Mar 2:
        // runningActual=5 → 5/(80/7) = 43.8%.
        assertEquals(80.0 / 7, series.get(0).windowTargets().get(1L), 0.0001);
        double week1Cumulative = series.get(0).totals().get(1L);
        assertEquals(43.8, week1Cumulative, 0.0001);
        // After both entries of 5, runningActual=10 → 10/(80/7) = 87.5%.
        double week2Cumulative = series.get(7).totals().get(1L);
        assertEquals(87.5, week2Cumulative, 0.0001);
    }

    @Test
    void testEmptyDataReturnsEmptySeries() {
        LocalDate anchor = LocalDate.of(2026, 3, 1);
        mockClock(anchor);
        Goal g = goal(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, anchor, anchor))
                .thenReturn(List.of());
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of());

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "7d", anchor);

        assertEquals(0, series.size());
    }

    @Test
    void testChartDataPointContainsRawValues() {
        LocalDate date = LocalDate.of(2026, 3, 1);
        mockClock(date);
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, date, date))
                .thenReturn(List.of(view(date, 5)));
        Goal g = goal(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                history(1L, LocalDate.of(2026, 2, 22), BigDecimal.valueOf(10), Period.WEEK)
        ));
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(date);

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "all", date);

        assertFalse(series.isEmpty());
        ChartDataPoint point = series.getLast();
        assertEquals(5.0, point.dailyRaw().get(1L), 0.0001);
        assertEquals(5.0, point.cumulativeRaw().get(1L), 0.0001);
    }

    // --- Range boundary tests ---

    @Test
    void testThirtyDayRangeProducesThirtyPoints() {
        LocalDate anchor = LocalDate.of(2026, 3, 31);
        mockClock(anchor);
        when(goalRepository.findAll()).thenReturn(List.of(goal(1L)));
        LocalDate from = anchor.minusDays(29); // exactly 30 days
        List<DailyEntryChartView> views = new ArrayList<>();
        for (int d = 0; d <= 29; d++) {
            LocalDate date = from.plusDays(d);
            views.add(view(date, d == 0 ? 5.0 : 0.0));
        }
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, from, anchor))
                .thenReturn(views);
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L))
                .thenReturn(List.of(history(1L, LocalDate.of(2026, 1, 1), BigDecimal.valueOf(10), Period.WEEK)));

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(goal(1L), "30d", anchor);

        assertEquals(30, series.size());
        assertEquals(from.toString(), series.getFirst().label());
        assertEquals(anchor.toString(), series.getLast().label());
    }

    @Test
    void testThreeHundredSixtyFiveDayRangeProduces365Points() {
        LocalDate anchor = LocalDate.of(2026, 3, 1);
        mockClock(anchor);
        when(goalRepository.findAll()).thenReturn(List.of(goal(1L)));
        LocalDate from = anchor.minusDays(364); // exactly 365 days
        List<DailyEntryChartView> views = new ArrayList<>();
        for (int d = 0; d <= 364; d++) {
            views.add(view(from.plusDays(d), 0.0));
        }
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, from, anchor))
                .thenReturn(views);
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L))
                .thenReturn(List.of(history(1L, LocalDate.of(2025, 1, 1), BigDecimal.valueOf(10), Period.WEEK)));

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(goal(1L), "365d", anchor);

        assertEquals(365, series.size());
        assertEquals(from.toString(), series.getFirst().label());
        assertEquals(anchor.toString(), series.getLast().label());
    }

    @Test
    void testYearRangeStartsOnJanuary1() {
        LocalDate anchor = LocalDate.of(2026, 3, 15);
        LocalDate yearEnd = LocalDate.of(2026, 12, 31);
        mockClock(anchor);
        LocalDate from = LocalDate.of(2026, 1, 1);
        // The "year" range now extends to end-of-year so the chart always shows
        // the full annual grid, not just elapsed days up to today.
        List<DailyEntryChartView> views = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(yearEnd); d = d.plusDays(1)) {
            views.add(view(d, 0.0));
        }
        when(dailyEntryRepository.findChartDataForAllGoals(from, yearEnd))
                .thenReturn(goalViews(1L, views));
        when(goalRepository.findAll()).thenReturn(List.of(goal(1L)));
        when(targetHistoryRepository.findByGoalIdInOrderByGoalIdAscValidFromAsc(List.of(1L)))
                .thenReturn(List.of(history(1L, LocalDate.of(2025, 12, 29), BigDecimal.valueOf(70), Period.WEEK)));

        List<ChartDataPoint> series = chartDataService.getChartDataForAllGoals("year", anchor);

        assertEquals(365, series.size()); // Jan 1 to Dec 31 = 365 days
        assertEquals(LocalDate.of(2026, 1, 1).toString(), series.getFirst().label());
        assertEquals(yearEnd.toString(), series.getLast().label());
    }

    // --- All range with different first entry dates ---

    @Test
    void testAllRangeWithDifferentFirstEntryDates() {
        LocalDate anchor = LocalDate.of(2026, 3, 10);
        mockClock(anchor);

        // Goal 1 has entries starting Mar 5, Goal 2 starting Mar 8
        LocalDate goal1From = LocalDate.of(2026, 3, 5);
        LocalDate goal2From = LocalDate.of(2026, 3, 8);

        // SQL generate_series fills all dates in range with zero for missing entries
        List<DailyEntryChartView> views1 = new ArrayList<>();
        views1.add(view(goal1From, 10));       // Mar 5
        views1.add(view(goal1From.plusDays(1), 10));  // Mar 6
        views1.add(view(goal1From.plusDays(2), 10));  // Mar 7
        views1.add(view(goal1From.plusDays(3), 10));  // Mar 8
        views1.add(view(goal1From.plusDays(4), 10));  // Mar 9
        views1.add(view(goal1From.plusDays(5), 0));     // Mar 10

        List<DailyEntryChartView> views2 = new ArrayList<>();
        views2.add(view(goal1From, 0));                     // Mar 5 (zero - before goal 2's first entry)
        views2.add(view(goal1From.plusDays(1), 0));         // Mar 6
        views2.add(view(goal1From.plusDays(2), 0));         // Mar 7
        views2.add(view(goal2From, 10));                     // Mar 8
        views2.add(view(goal2From.plusDays(1), 10));        // Mar 9
        views2.add(view(goal2From.plusDays(2), 0));          // Mar 10

        when(goalRepository.findAll()).thenReturn(List.of(goal(1L), goal(2L)));
        when(dailyEntryRepository.findChartDataForAllGoals(goal1From, anchor))
                .thenReturn(merge(goalViews(1L, views1), goalViews(2L, views2)));
        when(dailyEntryRepository.findMinEntryDate()).thenReturn(goal1From);
        when(dailyEntryRepository.findFirstEntryDateByGoalIds(List.of(1L, 2L)))
                .thenReturn(List.of(
                        new org.techkinglabs.dto.GoalFirstEntryView(1L, goal1From),
                        new org.techkinglabs.dto.GoalFirstEntryView(2L, goal2From)));
        when(targetHistoryRepository.findByGoalIdInOrderByGoalIdAscValidFromAsc(List.of(1L, 2L)))
                .thenReturn(List.of(
                        history(1L, LocalDate.of(2026, 1, 1), BigDecimal.valueOf(10), Period.WEEK),
                        history(2L, LocalDate.of(2026, 1, 1), BigDecimal.valueOf(10), Period.WEEK)
                ));

        List<ChartDataPoint> series = chartDataService.getChartDataForAllGoals("all", anchor);

        // "all" range: from earliest entry (Mar 5) to anchor (Mar 10) = 6 days
        assertEquals(6, series.size());
        assertEquals(goal1From.toString(), series.getFirst().label());
        // Goal 1 denominator: Mar 5-10 = 6 days * 10/7. Goal 2 starts
        // Mar 8, so its denominator is only Mar 8-10 = 3 days * 10/7 —
        // it is not penalised for goal 1's earlier start.
        assertEquals(60.0 / 7, series.getFirst().windowTargets().get(1L), 0.0001);
        assertEquals(30.0 / 7, series.getFirst().windowTargets().get(2L), 0.0001);
        // windowTargets is constant on every point.
        assertEquals(series.getFirst().windowTargets(), series.getLast().windowTargets());
        // First point: goal 1 has 10 → 10/(60/7) = 116.7%; goal 2 has 0.
        assertEquals(116.7, series.getFirst().goals().get(1L), 0.0001);
        assertEquals(0.0, series.getFirst().goals().get(2L), 0.0001);
        // Goal 2 ideal path stays 0 until its own start (Mar 8 = index 3),
        // then accrues 10/7 per day against its 30/7 denominator.
        assertEquals(0.0, series.get(2).idealPaths().get(2L), 0.0001);
        assertEquals(33.3, series.get(3).idealPaths().get(2L), 0.0001);
        assertEquals(100.0, series.getLast().idealPaths().get(2L), 0.0001);
    }

    // --- Combined chart tests ---

    @Test
    void testCombinedChartMultipleGoalsOnePointPerDate() {
        LocalDate anchor = LocalDate.of(2026, 3, 3);
        mockClock(anchor);
        LocalDate from = LocalDate.of(2026, 3, 1);

        Goal goal1 = goal(1L);
        Goal goal2 = goal(2L);

        // SQL generate_series fills all dates for each goal
        List<DailyEntryChartView> views1 = List.of(
                view(from, 5), view(from.plusDays(1), 0), view(from.plusDays(2), 5)
        );
        List<DailyEntryChartView> views2 = List.of(
                view(from, 10), view(from.plusDays(1), 10), view(from.plusDays(2), 0)
        );

        when(goalRepository.findAll()).thenReturn(List.of(goal1, goal2));
        when(dailyEntryRepository.findChartDataForAllGoals(from, anchor))
                .thenReturn(merge(goalViews(1L, views1), goalViews(2L, views2)));
        when(dailyEntryRepository.findMinEntryDate()).thenReturn(from);
        when(targetHistoryRepository.findByGoalIdInOrderByGoalIdAscValidFromAsc(List.of(1L, 2L)))
                .thenReturn(List.of(
                        history(1L, LocalDate.of(2026, 2, 22), BigDecimal.valueOf(10), Period.WEEK),
                        history(2L, LocalDate.of(2026, 2, 22), BigDecimal.valueOf(10), Period.WEEK)
                ));

        List<ChartDataPoint> series = chartDataService.getChartDataForAllGoals("all", anchor);

        // 3 dates: Mar 1, Mar 2, Mar 3
        assertEquals(3, series.size());
        assertEquals(from.toString(), series.get(0).label());
        assertEquals(from.plusDays(1).toString(), series.get(1).label());
        assertEquals(from.plusDays(2).toString(), series.get(2).label());
    }

    @Test
    void testCombinedChartMapsContainCorrectGoalIds() {
        LocalDate anchor = LocalDate.of(2026, 3, 2);
        mockClock(anchor);
        LocalDate from = LocalDate.of(2026, 3, 1);

        Goal goal1 = goal(1L);
        Goal goal2 = goal(2L);

        List<DailyEntryChartView> views1 = List.of(
                view(from, 5), view(from.plusDays(1), 5)
        );
        List<DailyEntryChartView> views2 = List.of(
                view(from, 10), view(from.plusDays(1), 0)
        );

        when(goalRepository.findAll()).thenReturn(List.of(goal1, goal2));
        when(dailyEntryRepository.findChartDataForAllGoals(from, anchor))
                .thenReturn(merge(goalViews(1L, views1), goalViews(2L, views2)));
        when(dailyEntryRepository.findMinEntryDate()).thenReturn(from);
        when(targetHistoryRepository.findByGoalIdInOrderByGoalIdAscValidFromAsc(List.of(1L, 2L)))
                .thenReturn(List.of(
                        history(1L, LocalDate.of(2026, 2, 22), BigDecimal.valueOf(10), Period.WEEK),
                        history(2L, LocalDate.of(2026, 2, 22), BigDecimal.valueOf(20), Period.WEEK)
                ));

        List<ChartDataPoint> series = chartDataService.getChartDataForAllGoals("all", anchor);

        assertFalse(series.isEmpty());
        ChartDataPoint point = series.getFirst();
        assertTrue(point.goals().containsKey(1L));
        assertTrue(point.goals().containsKey(2L));
        assertTrue(point.totals().containsKey(1L));
        assertTrue(point.totals().containsKey(2L));
        assertTrue(point.targets().containsKey(1L));
        assertTrue(point.targets().containsKey(2L));
        assertTrue(point.idealPaths().containsKey(1L));
        assertTrue(point.idealPaths().containsKey(2L));
        assertTrue(point.cumulativeRaw().containsKey(1L));
        assertTrue(point.cumulativeRaw().containsKey(2L));
        assertTrue(point.dailyRaw().containsKey(1L));
        assertTrue(point.dailyRaw().containsKey(2L));
        assertTrue(point.windowTargets().containsKey(1L));
        assertTrue(point.windowTargets().containsKey(2L));
    }

    // --- Target change mid-period ---

    @Test
    void testTargetChangeMidPeriod() {
        LocalDate mon = LocalDate.of(2026, 3, 2);   // Monday
        LocalDate wed = mon.plusDays(2);             // Wednesday
        localStorageChangeMidPeriod(mon, wed);
    }

    void localStorageChangeMidPeriod(LocalDate mon, LocalDate wed) {
        mockClock(wed);
        // Target changes from 10 to 20 on Tuesday (mid-week)
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, mon, wed))
                .thenReturn(List.of(
                        view(mon, 5),    // Monday, target=10
                        view(mon.plusDays(1), 0), // Tuesday, target now 20
                        view(wed, 5)     // Wednesday, target=20
                ));
        Goal g = goal(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                history(1L, LocalDate.of(2026, 2, 23), BigDecimal.valueOf(10), Period.WEEK),
                history(1L, LocalDate.of(2026, 3, 3), BigDecimal.valueOf(20), Period.WEEK)
        ));
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(mon);

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "all", wed);

        assertFalse(series.isEmpty());
        // Denominator Mar 2-4: 10/7 (Mon, old target) + 20/7 + 20/7 = 50/7.
        // Monday and Wednesday each did 5 → 5/(50/7) = 70%.
        assertEquals(50.0 / 7, series.get(0).windowTargets().get(1L), 0.0001);
        assertEquals(70.0, series.get(0).goals().get(1L), 0.0001);
        // goals() is daily progress: Wednesday's 5 is also 70% of the
        // window target. totals() is cumulative: 10/(50/7) = 140%.
        assertEquals(70.0, series.get(2).goals().get(1L), 0.0001);
        assertEquals(140.0, series.get(2).totals().get(1L), 0.0001);
        // Target field should reflect the effective target per date
        assertEquals(10.0, series.get(0).targets().get(1L), 0.0001);
        assertEquals(20.0, series.get(2).targets().get(1L), 0.0001);
    }

    // --- Period change in history ---

    @Test
    void testPeriodChangeInHistory() {
        LocalDate date1 = LocalDate.of(2026, 3, 1);
        LocalDate date2 = LocalDate.of(2026, 3, 8);
        LocalDate date3 = LocalDate.of(2026, 3, 15);
        mockClock(date3);

        // History: WEEK target=14 (effective Mar 1-7), DAY target=3 (effective Mar 8+)
        // WEEK: daily progress = actual / 14 * 100
        // DAY: daily progress = actual / 3 * 100
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, date1, date3))
                .thenReturn(List.of(
                        view(date1, 7),   // Week target=14 → 7/14 = 50%
                        view(date2, 2),    // Day target=3 → 2/3 = 66.7%
                        view(date3, 3)     // Day target=3 → 3/3 = 100%
                ));
        Goal g = goal(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                history(1L, LocalDate.of(2026, 2, 23), BigDecimal.valueOf(14), Period.WEEK),
                history(1L, LocalDate.of(2026, 3, 3), BigDecimal.valueOf(3), Period.DAY)
        ));
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(date1);

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "all", date3);

        assertFalse(series.isEmpty());
        // Period type change WEEK 14 → DAY 3 on Mar 3. Denominator
        // Mar 1-15: 2 days * 14/7 + 13 days * 3 = 4 + 39 = 43.
        assertEquals(43.0, series.get(0).windowTargets().get(1L), 0.0001);
        // date1: actual=7 → 7/43 = 16.3%
        assertEquals(14.0, series.get(0).targets().get(1L), 0.0001);
        assertEquals(16.3, series.get(0).goals().get(1L), 0.01);
        // date2: actual=2 → 2/43 = 4.7%
        assertEquals(3.0, series.get(1).targets().get(1L), 0.0001);
        assertEquals(4.7, series.get(1).goals().get(1L), 0.01);
        // date3: actual=3 → 3/43 = 7.0%
        assertEquals(3.0, series.get(2).targets().get(1L), 0.0001);
        assertEquals(7.0, series.get(2).goals().get(1L), 0.01);
    }

    // --- validFrom/validTo boundaries ---

    @Test
    void testValidToBoundaryRespectsHistory() {
        LocalDate mon = LocalDate.of(2026, 3, 2);
        LocalDate tue = mon.plusDays(1);
        LocalDate wed = mon.plusDays(2);
        mockClock(wed);

        // History with validTo: target=10 validMon-Tue, then period changes
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, mon, wed))
                .thenReturn(List.of(
                        view(mon, 10),  // target=10 → 100%
                        view(tue, 10),  // target=10 → 100%
                        view(wed, 5)    // target=5 (new period) → 100%
                ));
        Goal g = goal(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                historyWithTo(LocalDate.of(2026, 2, 23), LocalDate.of(2026, 3, 2), BigDecimal.valueOf(10)),
                historyWithTo(LocalDate.of(2026, 3, 3), null, BigDecimal.valueOf(5))
        ));
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(mon);

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "all", wed);

        // Denominator Mar 2-4: 10/7 + 5/7 + 5/7 = 20/7.
        // Mar 2 (Mon): target=10 (validTo=Mar 2, inclusive), actual 10 → 350%
        assertEquals(10.0, series.get(0).targets().get(1L), 0.0001);
        assertEquals(350.0, series.get(0).goals().get(1L), 0.0001);
        // Mar 4 (Wed): target=5 (new entry, validFrom=Mar 3), actual 5 → 175%
        assertEquals(5.0, series.get(2).targets().get(1L), 0.0001);
        assertEquals(175.0, series.get(2).goals().get(1L), 0.0001);
    }

    // --- Missing days and zero values ---

    @Test
    void testMissingDaysFilledWithZero() {
        LocalDate mon = LocalDate.of(2026, 4, 6);
        LocalDate wed = mon.plusDays(2);
        mockClock(wed);

        // SQL generate_series fills in Tuesday with 0
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, mon, wed))
                .thenReturn(List.of(
                        view(mon, 5),
                        view(mon.plusDays(1), 0),  // Tuesday (zero from SQL)
                        view(wed, 5)
                ));
        Goal g = goal(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                history(1L, LocalDate.of(2026, 4, 6), BigDecimal.valueOf(10), Period.WEEK)
        ));
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(mon);

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "all", wed);

        assertEquals(3, series.size());
        // Tuesday has zero daily value
        assertEquals(0.0, series.get(1).dailyRaw().get(1L), 0.0001);
        assertEquals(0.0, series.get(1).goals().get(1L), 0.0001);
        // Cumulative: 5 against a 3-day denominator of 30/7 → 116.7%
        assertEquals(116.7, series.get(1).totals().get(1L), 0.0001);
    }

    // --- Empty goals list and goal without entries ---

    @Test
    void testEmptyGoalListReturnsEmpty() {
        LocalDate anchor = LocalDate.of(2026, 3, 1);
        mockClock(anchor);
        when(goalRepository.findAll()).thenReturn(List.of());

        List<ChartDataPoint> series = chartDataService.getChartDataForAllGoals("all", anchor);

        assertEquals(0, series.size());
    }

    @Test
    void testGoalWithoutEntriesAfterRangeCalculation() {
        LocalDate anchor = LocalDate.of(2026, 3, 1);
        mockClock(anchor);
        LocalDate from = anchor.minusDays(6);
        when(goalRepository.findAll()).thenReturn(List.of(goal(1L)));
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, from, anchor))
                .thenReturn(List.of());
        when(targetHistoryRepository.findByGoalIdInOrderByGoalIdAscValidFromAsc(List.of(1L)))
                .thenReturn(List.of());

        List<ChartDataPoint> series = chartDataService.getChartDataForAllGoals("7d", anchor);

        assertEquals(0, series.size());
    }

    // --- Zero target, progress over 100%, progress decline ---

    @Test
    void testProgressOver100NotClippedForNonWeekRange() {
        // "all" range should NOT clip cumulative above 100%
        LocalDate date = LocalDate.of(2026, 3, 1);
        mockClock(date);
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, date, date))
                .thenReturn(List.of(view(date, 15)));
        Goal g = goal(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                history(1L, LocalDate.of(2026, 2, 22), BigDecimal.valueOf(10), Period.WEEK)
        ));
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(date);

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "all", date);

        assertFalse(series.isEmpty());
        // One day of WEEK 10: denominator 10/7, 15 actual = 1050%, unclipped.
        assertEquals(1050.0, series.getLast().goals().get(1L), 0.0001);
        assertEquals(1050.0, series.getLast().totals().get(1L), 0.0001);
    }

    @Test
    void testCumulativeNeverDecreasesAcrossPeriodBoundaries() {
        // Cumulative progress must be monotonically non-decreasing, even when a
        // new period begins (which would otherwise grow the denominator and
        // make the ratio drop).
        LocalDate date1 = LocalDate.of(2026, 3, 1);
        LocalDate date2 = LocalDate.of(2026, 3, 8);
        LocalDate date3 = LocalDate.of(2026, 3, 15);
        mockClock(date3);

        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, date1, date3))
                .thenReturn(List.of(
                        view(date1, 10),  // Week 1: 10/10 = 100%
                        view(date2, 0),    // Week 2 starts: runningTarget doubles, clamp keeps cumulative at 100%
                        view(date3, 0)     // Week 3: still clamped at 100%
                ));
        Goal g = goal(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                history(1L, LocalDate.of(2026, 2, 23), BigDecimal.valueOf(10), Period.WEEK)
        ));
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(date1);

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "all", date3);

        assertEquals(3, series.size());
        // Fixed window denominator (15 days * 10/7 = 150/7) ensures
        // cumulative never decreases: 10/(150/7) = 46.7% throughout.
        assertEquals(46.7, series.get(0).totals().get(1L), 0.01);
        assertEquals(46.7, series.get(1).totals().get(1L), 0.01);
        assertEquals(46.7, series.get(2).totals().get(1L), 0.01);
    }

    @Test
    void testZeroTargetProducesZeroPercentages() {
        LocalDate date = LocalDate.of(2026, 3, 1);
        mockClock(date);
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, date, date))
                .thenReturn(List.of(view(date, 5)));
        Goal g = goal(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                history(1L, LocalDate.of(2026, 1, 1), BigDecimal.ZERO, Period.WEEK)
        ));
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(date);

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "all", date);

        assertFalse(series.isEmpty());
        assertEquals(0.0, series.getLast().goals().get(1L), 0.0001);
        assertEquals(0.0, series.getLast().totals().get(1L), 0.0001);
        assertEquals(0.0, series.getLast().targets().get(1L), 0.0001);
    }

    @Test
    void testEmptyTargetHistoryFallbackToZero() {
        LocalDate date = LocalDate.of(2026, 3, 1);
        mockClock(date);
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, date, date))
                .thenReturn(List.of(view(date, 5)));
        Goal g = goal(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of());
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(date);

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "all", date);

        assertFalse(series.isEmpty());
        assertEquals(0.0, series.getLast().goals().get(1L), 0.0001);
        assertEquals(5.0, series.getLast().dailyRaw().get(1L), 0.0001);
        assertEquals(5.0, series.getLast().cumulativeRaw().get(1L), 0.0001);
    }

    // --- Null anchor, unknown range ---

    @Test
    void testNullAnchorDefaultsToToday() {
        LocalDate today = LocalDate.of(2026, 3, 10);
        mockClock(today);
        LocalDate from = today.minusDays(6); // 7d
        List<DailyEntryChartView> views = new ArrayList<>();
        for (int d = 0; d <= 6; d++) {
            views.add(view(from.plusDays(d), 0.0));
        }
        when(goalRepository.findAll()).thenReturn(List.of(goal(1L)));
        when(dailyEntryRepository.findChartDataForAllGoals(from, today))
                .thenReturn(goalViews(1L, views));
        when(targetHistoryRepository.findByGoalIdInOrderByGoalIdAscValidFromAsc(List.of(1L)))
                .thenReturn(List.of());

        List<ChartDataPoint> series = chartDataService.getChartDataForAllGoals("7d", null);

        assertEquals(7, series.size());
        assertEquals(from.toString(), series.getFirst().label());
        assertEquals(today.toString(), series.getLast().label());
    }

    @Test
    void testUnknownRangeTreatedAsAll() {
        LocalDate today = LocalDate.of(2026, 3, 10);
        mockClock(today);
        LocalDate earliest = LocalDate.of(2026, 3, 1);
        when(goalRepository.findAll()).thenReturn(List.of(goal(1L)));
        when(dailyEntryRepository.findMinEntryDate()).thenReturn(earliest);
        when(dailyEntryRepository.findChartDataForAllGoals(earliest, today))
                .thenReturn(goalViews(1L, List.of(view(earliest, 5))));
        when(targetHistoryRepository.findByGoalIdInOrderByGoalIdAscValidFromAsc(List.of(1L)))
                .thenReturn(List.of());

        List<ChartDataPoint> series = chartDataService.getChartDataForAllGoals("unknown", today);

        // "unknown" range → from = null → treated as "all" → uses earliest entry date
        assertFalse(series.isEmpty());
    }

    // --- Ideal path test ---

    @Test
    void testIdealPathProportionalToDenominator() {
        LocalDate date1 = LocalDate.of(2026, 3, 1);
        LocalDate date3 = LocalDate.of(2026, 3, 3);
        mockClock(date3);
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, date1, date3))
                .thenReturn(List.of(
                        view(date1, 0),
                        view(date1.plusDays(1), 0),
                        view(date3, 0)
                ));
        Goal g = goal(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                history(1L, LocalDate.of(2026, 2, 22), BigDecimal.valueOf(10), Period.WEEK)
        ));
        when(dailyEntryRepository.findMinEntryDateByGoalId(1L)).thenReturn(date1);

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "all", date3);

        assertEquals(3, series.size());
        // Cumulative denominator through each date (10/7 per day against
        // a 30/7 window): 33.3, 66.7, 100 — not index-linear 0/50/100.
        assertEquals(33.3, series.get(0).idealPaths().get(1L), 0.0001);
        assertEquals(66.7, series.get(1).idealPaths().get(1L), 0.0001);
        assertEquals(100.0, series.get(2).idealPaths().get(1L), 0.0001);
    }

    // --- Pause / late start: denominator accrues only on covered days ---

    @Test
    void testPauseMonToWedResumeThuProportionalDenominator() {
        LocalDate mon = LocalDate.of(2026, 3, 2);
        LocalDate thu = mon.plusDays(3);
        LocalDate sun = mon.plusDays(6);
        mockClock(thu);
        List<DailyEntryChartView> views = new ArrayList<>();
        for (int d = 0; d < 7; d++) {
            views.add(view(mon.plusDays(d), d == 3 ? 100 : 0));
        }
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, mon, sun))
                .thenReturn(views);
        Goal g = goal(1L);
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                historyWithTo(LocalDate.of(2026, 2, 2), LocalDate.of(2026, 3, 1), BigDecimal.valueOf(100)),
                history(1L, thu, BigDecimal.valueOf(100), Period.WEEK)
        ));

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "week", thu);

        // Pause Mon-Wed accrues no denominator; Thu-Sun accrue
        // 4 * 100/7 = 400/7. Thursday's 100 actual → 175%.
        assertEquals(400.0 / 7, series.get(3).windowTargets().get(1L), 0.0001);
        assertEquals(175.0, series.get(3).totals().get(1L), 0.0001);
        // Ideal path is flat through the pause, then 25% per covered day.
        assertEquals(0.0, series.get(2).idealPaths().get(1L), 0.0001);
        assertEquals(25.0, series.get(3).idealPaths().get(1L), 0.0001);
        assertEquals(100.0, series.getLast().idealPaths().get(1L), 0.0001);
    }

    @Test
    void testGoalCreatedMidWeekProportionalDenominator() {
        LocalDate mon = LocalDate.of(2026, 3, 2);
        LocalDate wed = mon.plusDays(2);
        LocalDate sun = mon.plusDays(6);
        mockClock(wed);
        List<DailyEntryChartView> views = new ArrayList<>();
        for (int d = 0; d < 7; d++) {
            views.add(view(mon.plusDays(d), d == 2 ? 100 : 0));
        }
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, mon, sun))
                .thenReturn(views);
        Goal g = goal(1L);
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                history(1L, wed, BigDecimal.valueOf(100), Period.WEEK)
        ));

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "week", wed);

        // Denominator Wed-Sun only: 5 * 100/7 = 500/7; 100 actual → 140%.
        assertEquals(500.0 / 7, series.get(2).windowTargets().get(1L), 0.0001);
        assertEquals(140.0, series.get(2).totals().get(1L), 0.0001);
    }

    @Test
    void testYearTargetStartingInJuneProportionalDenominator() {
        LocalDate jan1 = LocalDate.of(2026, 1, 1);
        LocalDate dec31 = LocalDate.of(2026, 12, 31);
        LocalDate jun15 = LocalDate.of(2026, 6, 15);
        mockClock(jun15);
        when(dailyEntryRepository.findChartDataByGoalIdAndDateBetween(1L, jan1, dec31))
                .thenReturn(List.of(view(jun15, 36500)));
        Goal g = goal(1L);
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(
                history(1L, LocalDate.of(2026, 6, 1), BigDecimal.valueOf(36500), Period.YEAR)
        ));

        List<ChartDataPoint> series = chartDataService.getChartDataForGoal(g, "year", jun15);

        // Denominator accrues only Jun 1 - Dec 31 (214 days) at
        // 36500/365 = 100/day → 21400; the uncovered Jan-May stretch
        // contributes nothing. 36500 actual → 170.6%.
        assertEquals(21400.0, series.getFirst().windowTargets().get(1L), 0.0001);
        assertEquals(170.6, series.getFirst().totals().get(1L), 0.0001);
        // Ideal through Jun 15: 15 covered days * 100 / 21400 = 7.0%.
        assertEquals(7.0, series.getFirst().idealPaths().get(1L), 0.0001);
    }

    // --- Proportional denominator: every period type ---

    @Test
    void testDailyEquivalentForEveryPeriodOverAWeek() {
        LocalDate mon = LocalDate.of(2026, 3, 2);
        LocalDate sun = mon.plusDays(6);
        // Targets chosen so each period's daily equivalent is 10 on its
        // accruing days: DAY 10, WEEK 70/7, WORKWEEK 50/5 (Mon-Fri),
        // WEEKEND 20/2 (Sat-Sun), MONTH 310/31 (March), YEAR 3650/365.
        record Case(Period period, double target, double expectedWindow) {}
        List<Case> cases = List.of(
                new Case(Period.DAY, 10, 70),
                new Case(Period.WEEK, 70, 70),
                new Case(Period.WORKWEEK, 50, 50),
                new Case(Period.WEEKEND, 20, 20),
                new Case(Period.MONTH, 310, 70),
                new Case(Period.YEAR, 3650, 70));
        for (Case c : cases) {
            List<ChartDataPoint> series = singleGoalSeries("week", mon, sun,
                    dailyViews(mon, 0, 0, 0, 0, 0, 0, 0),
                    List.of(history(1L, LocalDate.of(2026, 1, 1),
                            BigDecimal.valueOf(c.target()), c.period())));
            assertEquals(c.expectedWindow(), series.getFirst().windowTargets().get(1L), 0.0001,
                    c.period().name());
            assertEquals(100.0, series.getLast().idealPaths().get(1L), 0.0001, c.period().name());
        }
    }

    @Test
    void testMonthDenominatorUsesActualDaysInMonth() {
        // February 2026 has 28 days: MONTH 280 accrues 10/day.
        LocalDate feb1 = LocalDate.of(2026, 2, 1);
        LocalDate feb28 = LocalDate.of(2026, 2, 28);
        List<ChartDataPoint> series = singleGoalSeries("all", feb1, feb28,
                List.of(view(feb1, 140), view(feb28, 140)),
                List.of(history(1L, feb1, BigDecimal.valueOf(280), Period.MONTH)));
        assertEquals(280.0, series.getFirst().windowTargets().get(1L), 0.0001);
        assertEquals(50.0, series.getFirst().totals().get(1L), 0.0001);
        assertEquals(100.0, series.getLast().totals().get(1L), 0.0001);
        // Ideal after Feb 1: one day of denominator, 10/280 = 3.6%.
        assertEquals(3.6, series.getFirst().idealPaths().get(1L), 0.0001);

        // Leap February 2024 has 29 days: MONTH 290 also accrues 10/day.
        LocalDate leapFeb1 = LocalDate.of(2024, 2, 1);
        LocalDate leapFeb29 = LocalDate.of(2024, 2, 29);
        List<ChartDataPoint> leap = singleGoalSeries("all", leapFeb1, leapFeb29,
                List.of(view(leapFeb1, 0), view(leapFeb29, 290)),
                List.of(history(1L, leapFeb1, BigDecimal.valueOf(290), Period.MONTH)));
        assertEquals(290.0, leap.getFirst().windowTargets().get(1L), 0.0001);
        assertEquals(100.0, leap.getLast().totals().get(1L), 0.0001);

        // Crossing a month boundary re-divides by the new month's length:
        // Jan 30-31 at 310/31 = 10/day, Feb 1-2 at 310/28 per day.
        LocalDate jan30 = LocalDate.of(2026, 1, 30);
        LocalDate feb2 = LocalDate.of(2026, 2, 2);
        List<ChartDataPoint> crossing = singleGoalSeries("all", jan30, feb2,
                dailyViews(jan30, 0, 0, 0, 0),
                List.of(history(1L, LocalDate.of(2026, 1, 1), BigDecimal.valueOf(310), Period.MONTH)));
        assertEquals(20.0 + 2 * (310.0 / 28), crossing.getFirst().windowTargets().get(1L), 0.0001);
    }

    @Test
    void testYearDenominatorUsesActualDaysInYear() {
        // Leap year 2024: YEAR 3660 accrues 10/day over 366 days.
        LocalDate jan1 = LocalDate.of(2024, 1, 1);
        LocalDate dec31 = LocalDate.of(2024, 12, 31);
        List<ChartDataPoint> series = singleGoalSeries("all", jan1, dec31,
                List.of(view(jan1, 0), view(dec31, 3660)),
                List.of(history(1L, jan1, BigDecimal.valueOf(3660), Period.YEAR)));
        assertEquals(3660.0, series.getFirst().windowTargets().get(1L), 0.0001);
        assertEquals(100.0, series.getLast().totals().get(1L), 0.0001);
    }

    @Test
    void testWorkweekWeekendEntryCountsButDenominatorIsWeekdaysOnly() {
        LocalDate mon = LocalDate.of(2026, 3, 2);
        LocalDate sun = mon.plusDays(6);
        // Only entry is Saturday 10, against WORKWEEK 50.
        List<ChartDataPoint> series = singleGoalSeries("week", mon, sun,
                dailyViews(mon, 0, 0, 0, 0, 0, 10, 0),
                List.of(history(1L, LocalDate.of(2026, 1, 1), BigDecimal.valueOf(50), Period.WORKWEEK)));

        assertEquals(50.0, series.getFirst().windowTargets().get(1L), 0.0001);
        // Saturday is covered (target shown) so the entry counts toward
        // the percent numerator even though Saturday accrues no
        // denominator: 10/50 = 20%.
        assertEquals(50.0, series.get(5).targets().get(1L), 0.0001);
        assertEquals(20.0, series.get(5).goals().get(1L), 0.0001);
        assertEquals(20.0, series.get(5).totals().get(1L), 0.0001);
        // Ideal path reaches 100% on Friday and stays flat over the weekend.
        assertEquals(100.0, series.get(4).idealPaths().get(1L), 0.0001);
        assertEquals(100.0, series.get(5).idealPaths().get(1L), 0.0001);
        assertEquals(100.0, series.get(6).idealPaths().get(1L), 0.0001);
    }

    @Test
    void testWeekendWeekdayEntryCountsButDenominatorIsWeekendOnly() {
        LocalDate mon = LocalDate.of(2026, 3, 2);
        LocalDate sun = mon.plusDays(6);
        // Wednesday 5 and Saturday 10, against WEEKEND 20.
        List<ChartDataPoint> series = singleGoalSeries("week", mon, sun,
                dailyViews(mon, 0, 0, 5, 0, 0, 10, 0),
                List.of(history(1L, LocalDate.of(2026, 1, 1), BigDecimal.valueOf(20), Period.WEEKEND)));

        assertEquals(20.0, series.getFirst().windowTargets().get(1L), 0.0001);
        // Wednesday is covered, so its entry counts: 5/20 = 25%, while
        // the ideal path has not accrued anything yet.
        assertEquals(20.0, series.get(2).targets().get(1L), 0.0001);
        assertEquals(25.0, series.get(2).goals().get(1L), 0.0001);
        assertEquals(25.0, series.get(2).totals().get(1L), 0.0001);
        assertEquals(0.0, series.get(2).idealPaths().get(1L), 0.0001);
        assertEquals(0.0, series.get(4).idealPaths().get(1L), 0.0001);
        // Saturday: cumulative 15/20 = 75%, ideal 50%; Sunday ideal 100%.
        assertEquals(75.0, series.get(5).totals().get(1L), 0.0001);
        assertEquals(50.0, series.get(5).idealPaths().get(1L), 0.0001);
        assertEquals(100.0, series.get(6).idealPaths().get(1L), 0.0001);
    }

    @Test
    void testPauseEntriesExcludedFromPercentButIncludedInRaw() {
        LocalDate mon = LocalDate.of(2026, 3, 2);
        LocalDate sat = mon.plusDays(5);
        // DAY 10 Mon-Tue, pause Wed-Thu, DAY 10 again from Friday.
        // (Mar 2 2026 is Monday; window Mar 2-7, views every day.)
        List<ChartDataPoint> series = singleGoalSeries("all", mon, sat,
                dailyViews(mon, 10, 10, 10, 10, 10, 10),
                List.of(
                        historyRange(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 3),
                                BigDecimal.TEN, Period.DAY),
                        history(1L, LocalDate.of(2026, 3, 6), BigDecimal.TEN, Period.DAY)));

        // Denominator: Mar 2, 3, 6, 7 covered = 40 (pause days accrue 0).
        assertEquals(40.0, series.getFirst().windowTargets().get(1L), 0.0001);
        assertEquals(25.0, series.get(0).totals().get(1L), 0.0001);
        assertEquals(50.0, series.get(1).totals().get(1L), 0.0001);
        // Pause days: daily/cumulative percent frozen, raw keeps growing.
        assertEquals(0.0, series.get(2).goals().get(1L), 0.0001);
        assertEquals(50.0, series.get(2).totals().get(1L), 0.0001);
        assertEquals(50.0, series.get(3).totals().get(1L), 0.0001);
        assertEquals(10.0, series.get(2).dailyRaw().get(1L), 0.0001);
        assertEquals(30.0, series.get(2).cumulativeRaw().get(1L), 0.0001);
        assertEquals(40.0, series.get(3).cumulativeRaw().get(1L), 0.0001);
        assertEquals(0.0, series.get(2).targets().get(1L), 0.0001);
        // Ideal path flat through the pause too.
        assertEquals(50.0, series.get(2).idealPaths().get(1L), 0.0001);
        assertEquals(50.0, series.get(3).idealPaths().get(1L), 0.0001);
        // Resumed days count again; final percent excludes the 20 paused
        // actual but raw includes all 60.
        assertEquals(75.0, series.get(4).totals().get(1L), 0.0001);
        assertEquals(100.0, series.get(5).totals().get(1L), 0.0001);
        assertEquals(60.0, series.get(5).cumulativeRaw().get(1L), 0.0001);
    }

    @Test
    void testMidMonthStartAccruesFromStartDateOnly() {
        LocalDate mon = LocalDate.of(2026, 3, 2);
        LocalDate sun = mon.plusDays(6);
        // MONTH 310 (10/day in March) starting Wednesday of this week:
        // bounded week window, denominator Wed-Sun = 50.
        List<ChartDataPoint> series = singleGoalSeries("week", mon, sun,
                dailyViews(mon, 0, 0, 50, 0, 0, 0, 0),
                List.of(history(1L, mon.plusDays(2), BigDecimal.valueOf(310), Period.MONTH)));
        assertEquals(50.0, series.getFirst().windowTargets().get(1L), 0.0001);
        assertEquals(100.0, series.get(2).totals().get(1L), 0.0001);
        assertEquals(0.0, series.get(1).idealPaths().get(1L), 0.0001);
        assertEquals(20.0, series.get(2).idealPaths().get(1L), 0.0001);
    }

    @Test
    void testBoundedAllGoalsRangeUsesFullWindowForLaterStarter() {
        LocalDate anchor = LocalDate.of(2026, 3, 10);
        LocalDate from = anchor.minusDays(6);
        mockClock(anchor);
        when(goalRepository.findAll()).thenReturn(List.of(goal(1L), goal(2L)));
        // Goal 2 only has entries near the end, but a bounded range must
        // not shift its denominator start (that is all-range only).
        when(dailyEntryRepository.findChartDataForAllGoals(from, anchor)).thenReturn(merge(
                goalViews(1L, dailyViews(from, 0, 0, 0, 0, 0, 0, 0)),
                goalViews(2L, dailyViews(from, 0, 0, 0, 0, 0, 0, 70))));
        when(targetHistoryRepository.findByGoalIdInOrderByGoalIdAscValidFromAsc(List.of(1L, 2L)))
                .thenReturn(List.of(
                        history(1L, LocalDate.of(2026, 1, 1), BigDecimal.valueOf(70), Period.WEEK),
                        history(2L, LocalDate.of(2026, 1, 1), BigDecimal.valueOf(70), Period.WEEK)));

        List<ChartDataPoint> series = chartDataService.getChartDataForAllGoals("7d", anchor);

        assertEquals(70.0, series.getFirst().windowTargets().get(1L), 0.0001);
        assertEquals(70.0, series.getFirst().windowTargets().get(2L), 0.0001);
        assertEquals(100.0, series.getLast().totals().get(2L), 0.0001);
        verify(dailyEntryRepository, never()).findFirstEntryDateByGoalIds(any());
    }

    @Test
    void testSinglePointIdealPathIsFinite() {
        LocalDate date = LocalDate.of(2026, 3, 2);
        List<ChartDataPoint> series = singleGoalSeries("all", date, date,
                List.of(view(date, 10)),
                List.of(history(1L, LocalDate.of(2026, 1, 1), BigDecimal.valueOf(70), Period.WEEK)));
        assertEquals(1, series.size());
        // The single day is the whole window: denominator 10, ideal 100%.
        assertEquals(10.0, series.getFirst().windowTargets().get(1L), 0.0001);
        assertEquals(100.0, series.getFirst().idealPaths().get(1L), 0.0001);
        assertEquals(100.0, series.getFirst().totals().get(1L), 0.0001);
    }

    // --- Shared parity fixture (backend/frontend denominator rule) ---

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ParityFixture(List<ParityCase> cases) {
    }

    private record ParityCase(String name, List<ParitySegment> history,
                              ParityWindow window, double expectedWindowTarget) {
    }

    private record ParitySegment(String validFrom, String validTo, double value, Period period) {
    }

    private record ParityWindow(String from, String to) {
    }

    /**
     * The denominator rule exists twice: here and in the frontend's
     * goalMath.ts (sumDailyEquivalents). Both sides assert the same
     * shared/window-target-parity.json cases so the copies cannot drift
     * silently. CI runs backend tests from backend/, hence ../shared;
     * the plain shared/ fallback covers running from the repo root.
     */
    @Test
    void windowTargetMatchesSharedParityFixture() throws Exception {
        Path fixture = List.of(
                        Path.of("../shared/window-target-parity.json"),
                        Path.of("shared/window-target-parity.json"))
                .stream()
                .filter(Files::exists)
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "shared/window-target-parity.json not found from " + Path.of("").toAbsolutePath()));
        ParityFixture parsed = JsonMapper.builder().build()
                .readValue(fixture.toFile(), ParityFixture.class);
        assertFalse(parsed.cases().isEmpty(), "parity fixture must contain cases");

        for (ParityCase parityCase : parsed.cases()) {
            List<TargetHistory> histories = parityCase.history().stream()
                    .map(segment -> {
                        TargetHistory h = new TargetHistory();
                        h.setGoalId(1L);
                        h.setValidFrom(LocalDate.parse(segment.validFrom()));
                        h.setValidTo(segment.validTo() != null
                                ? LocalDate.parse(segment.validTo()) : null);
                        h.setTargetValue(BigDecimal.valueOf(segment.value()));
                        h.setPeriod(segment.period());
                        return h;
                    })
                    .toList();
            double actual = ChartDataService.windowTarget(histories,
                    LocalDate.parse(parityCase.window().from()),
                    LocalDate.parse(parityCase.window().to()));
            assertEquals(parityCase.expectedWindowTarget(), actual, 1e-6,
                    () -> "parity case " + parityCase.name());
        }
    }
}
