package org.techkinglabs.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.techkinglabs.dto.ChartDataPoint;
import org.techkinglabs.dto.DailyEntryChartView;
import org.techkinglabs.entity.Goal;
import org.techkinglabs.entity.TargetHistory;
import org.techkinglabs.repository.DailyEntryRepository;
import org.techkinglabs.repository.GoalRepository;
import org.techkinglabs.repository.TargetHistoryRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ChartDataService {

    private final DailyEntryRepository dailyEntryRepository;
    private final GoalRepository goalRepository;
    private final TargetHistoryRepository targetHistoryRepository;
    private final Clock clock;

    public ChartDataService(DailyEntryRepository dailyEntryRepository,
                             GoalRepository goalRepository,
                             TargetHistoryRepository targetHistoryRepository,
                             Clock clock) {
        this.dailyEntryRepository = dailyEntryRepository;
        this.goalRepository = goalRepository;
        this.targetHistoryRepository = targetHistoryRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ChartDataPoint> getChartDataForAllGoals(String range, LocalDate anchor) {
        LocalDate today = LocalDate.now(clock);
        LocalDate anchorDate = anchor != null ? anchor : today;
        LocalDate from = calculateFromRange(range, anchorDate);
        // Extend "week" / "year" ranges to the end of the period so the chart
        // shows the full grid even on the first day of the period.
        LocalDate to = calculateToForRange(range, anchorDate);

        List<Goal> goals = goalRepository.findAll();
        if (goals.isEmpty()) {
            return List.of();
        }

        List<Long> goalIds = goals.stream().map(Goal::getId).toList();
        List<TargetHistory> allHistories = targetHistoryRepository.findByGoalIdInOrderByGoalIdAscValidFromAsc(goalIds);
        Map<Long, List<TargetHistory>> historiesByGoal = allHistories.stream()
                .collect(Collectors.groupingBy(TargetHistory::getGoalId,
                        Collectors.collectingAndThen(Collectors.toList(), list -> {
                            list.sort(Comparator.comparing(TargetHistory::getValidFrom));
                            return list;
                        })));

        // All-range (from == null): the window starts at the earliest entry
        // across goals, but each goal's denominator starts at its own first
        // entry so a later-starting goal is not penalised for the stretch
        // before it existed. Bounded ranges use the full window for every
        // goal; target history zeroes the pre-start/pause stretch itself.
        Map<Long, LocalDate> denominatorStarts = new HashMap<>();
        if (from == null) {
            from = dailyEntryRepository.findMinEntryDate();
            if (from == null) {
                return List.of();
            }
            var firstEntries = dailyEntryRepository.findFirstEntryDateByGoalIds(goalIds);
            if (firstEntries != null) {
                for (var row : firstEntries) {
                    if (row.firstEntryDate() != null) {
                        denominatorStarts.put(row.goalId(),
                                row.firstEntryDate().isAfter(from) ? row.firstEntryDate() : from);
                    }
                }
            }
        }

        // One query for the whole goal x day grid, grouped back per goal.
        Map<Long, Goal> goalsById = goals.stream()
                .collect(Collectors.toMap(Goal::getId, g -> g));
        Map<Goal, List<DailyEntryChartView>> viewsByGoal = new HashMap<>();
        for (var row : dailyEntryRepository.findChartDataForAllGoals(from, to)) {
            Goal goal = goalsById.get(row.goalId());
            if (goal != null) {
                viewsByGoal.computeIfAbsent(goal, g -> new ArrayList<>())
                        .add(new DailyEntryChartView(row.entryDate(), row.actualValue()));
            }
        }

        // Merge all goals' views by date
        Map<LocalDate, Map<Long, BigDecimal>> dailyValuesByDate = mergeViewsByDate(viewsByGoal);

        return buildMergedSeries(dailyValuesByDate, historiesByGoal, goals, from, to, denominatorStarts);
    }

    @Transactional(readOnly = true)
    public List<ChartDataPoint> getChartDataForGoal(Goal goal, String range, LocalDate endInterval) {
        Long goalId = goal.getId();
        LocalDate today = LocalDate.now(clock);
        endInterval = endInterval != null ? endInterval : today;
        LocalDate from = calculateFromRange(range, endInterval);
        // For calendar-aligned ranges ("week", "year") the window extends to
        // the end of the period so users see the full grid even on the first
        // day of the period (e.g. Monday shows all 7 days of the week).
        LocalDate to = calculateToForRange(range, endInterval);

        if (from == null) {
            LocalDate earliest = dailyEntryRepository.findMinEntryDateByGoalId(goalId);
            if (earliest == null) {
                return List.of();
            }
            from = earliest;
        }

        List<DailyEntryChartView> views = dailyEntryRepository.findChartDataByGoalIdAndDateBetween(goalId, from, to);
        if (views.isEmpty()) {
            return List.of();
        }

        List<TargetHistory> histories = targetHistoryRepository.findByGoalIdOrderByValidFromAsc(goalId);
        Map<Long, List<TargetHistory>> historiesByGoal = Map.of(goalId, histories);
        Map<Goal, List<DailyEntryChartView>> viewsByGoal = Map.of(goal, views);

        Map<LocalDate, Map<Long, BigDecimal>> dailyValuesByDate = mergeViewsByDate(viewsByGoal);

        // Single goal: "all" already starts at this goal's first entry and
        // bounded ranges use the full window, so no per-goal start shift.
        return buildMergedSeries(dailyValuesByDate, historiesByGoal, List.of(goal), from, to, Map.of());
    }

    private Map<LocalDate, Map<Long, BigDecimal>> mergeViewsByDate(Map<Goal, List<DailyEntryChartView>> viewsByGoal) {
        Map<LocalDate, Map<Long, BigDecimal>> result = new TreeMap<>();
        for (Map.Entry<Goal, List<DailyEntryChartView>> entry : viewsByGoal.entrySet()) {
            Long goalId = entry.getKey().getId();
            for (DailyEntryChartView v : entry.getValue()) {
                result.computeIfAbsent(v.entryDate(), _ -> new HashMap<>())
                        .merge(goalId,
                                v.actualValue() != null ? v.actualValue() : BigDecimal.ZERO,
                                BigDecimal::add);
            }
        }
        return result;
    }

    /**
     * Semantics contract (shared with the frontend):
     * <ul>
     *   <li>Each date covered by an effective target contributes a daily
     *       equivalent of that target: DAY target/1, WEEK target/7,
     *       WORKWEEK target/5 on Mon-Fri (0 Sat-Sun), WEEKEND target/2 on
     *       Sat-Sun (0 Mon-Fri), MONTH target/days in that calendar month,
     *       YEAR target/days in that calendar year. A pause (no covering
     *       target) contributes 0.</li>
     *   <li>{@code windowTargets} per goal is the sum of daily equivalents
     *       over the window, starting at {@code denominatorStarts} for that
     *       goal when present (all-goals/all-range later starters) and at
     *       {@code from} otherwise.</li>
     *   <li>Percent numerator: entries on covered dates count even when
     *       that date's daily equivalent is 0 (e.g. a Saturday entry for a
     *       WORKWEEK goal); entries during a pause are excluded from the
     *       percent numerator but included in the raw series.</li>
     *   <li>Cumulative percent = cumulative eligible actual / windowTarget;
     *       daily percent = eligible daily actual / windowTarget; ideal
     *       path = cumulative daily-equivalent denominator through that
     *       date / windowTarget * 100.</li>
     * </ul>
     */
    private List<ChartDataPoint> buildMergedSeries(Map<LocalDate, Map<Long, BigDecimal>> dailyValuesByDate,
                                                   Map<Long, List<TargetHistory>> historiesByGoal,
                                                   List<Goal> goals,
                                                   LocalDate from,
                                                   LocalDate to,
                                                   Map<Long, LocalDate> denominatorStarts) {

        if (dailyValuesByDate.isEmpty()) {
            return List.of();
        }

        Set<Long> goalIds = goals.stream().map(Goal::getId).collect(Collectors.toCollection(LinkedHashSet::new));

        // Fixed window denominator per goal, plus the cumulative
        // denominator through each date (the ideal path numerator).
        Map<Long, Double> windowTargets = new HashMap<>();
        Map<Long, NavigableMap<LocalDate, Double>> cumulativeDenominator = new HashMap<>();
        for (Long gid : goalIds) {
            List<TargetHistory> histories = historiesByGoal.getOrDefault(gid, List.of());
            LocalDate start = denominatorStarts.getOrDefault(gid, from);
            if (start.isBefore(from)) {
                start = from;
            }
            NavigableMap<LocalDate, Double> byDate = cumulativeDenominator(histories, start, to);
            cumulativeDenominator.put(gid, byDate);
            windowTargets.put(gid, byDate.isEmpty() ? 0.0 : byDate.lastEntry().getValue());
        }
        // Constant on every point; share one immutable copy.
        Map<Long, Double> windowTargetsView = Map.copyOf(windowTargets);

        // Per-goal running actuals: raw (every entry) and percent-eligible
        // (only entries on dates covered by a target).
        Map<Long, BigDecimal> runningRaw = new HashMap<>();
        Map<Long, BigDecimal> runningEligible = new HashMap<>();
        for (Long gid : goalIds) {
            runningRaw.put(gid, BigDecimal.ZERO);
            runningEligible.put(gid, BigDecimal.ZERO);
        }

        List<LocalDate> allDates = dailyValuesByDate.keySet().stream().sorted().toList();
        List<ChartDataPoint> points = new ArrayList<>();

        for (LocalDate date : allDates) {
            Map<Long, BigDecimal> dailyMap = dailyValuesByDate.getOrDefault(date, Map.of());

            Map<Long, Double> goalsMap = new HashMap<>();
            Map<Long, Double> totalsMap = new HashMap<>();
            Map<Long, Double> targetsMap = new HashMap<>();
            Map<Long, Double> idealPathsMap = new HashMap<>();
            Map<Long, Double> cumulativeRawMap = new HashMap<>();
            Map<Long, Double> dailyRawMap = new HashMap<>();

            for (Long gid : goalIds) {
                List<TargetHistory> histories = historiesByGoal.getOrDefault(gid, List.of());
                Optional<TargetHistory> effective = TargetHistory.effectiveOn(histories, date);

                BigDecimal dailyActual = dailyMap.getOrDefault(gid, BigDecimal.ZERO);
                BigDecimal rRaw = runningRaw.get(gid).add(dailyActual);
                runningRaw.put(gid, rRaw);
                BigDecimal dailyEligible = effective.isPresent() ? dailyActual : BigDecimal.ZERO;
                BigDecimal rEligible = runningEligible.get(gid).add(dailyEligible);
                runningEligible.put(gid, rEligible);

                double wTarget = windowTargets.get(gid);
                double dailyProgress = wTarget > 0
                        ? (dailyEligible.doubleValue() / wTarget) * 100.0
                        : 0.0;
                double cumulative = wTarget > 0
                        ? (rEligible.doubleValue() / wTarget) * 100.0
                        : 0.0;

                double idealPct = 0.0;
                if (wTarget > 0) {
                    var through = cumulativeDenominator.get(gid).floorEntry(date);
                    double denominatorThrough = through != null ? through.getValue() : 0.0;
                    idealPct = (denominatorThrough / wTarget) * 100.0;
                }

                goalsMap.put(gid, round1(dailyProgress));
                totalsMap.put(gid, round1(cumulative));
                targetsMap.put(gid, effective.map(h -> h.getTargetValue().doubleValue()).orElse(0.0));
                idealPathsMap.put(gid, round1(idealPct));
                cumulativeRawMap.put(gid, rRaw.doubleValue());
                dailyRawMap.put(gid, dailyActual.doubleValue());
            }

            points.add(new ChartDataPoint(
                    date.toString(),
                    goalsMap,
                    totalsMap,
                    targetsMap,
                    idealPathsMap,
                    cumulativeRawMap,
                    dailyRawMap,
                    windowTargetsView
            ));
        }

        return points;
    }

    /**
     * Daily equivalent of the target effective on {@code date}; 0 when no
     * target covers the date (pause / before start / after end) and 0 on
     * the off-days of WORKWEEK (Sat-Sun) and WEEKEND (Mon-Fri) targets.
     */
    /**
     * Cumulative denominator through each date of the inclusive window
     * [from, to]: the running sum of daily equivalents. The final value
     * is the window target behind the percent lines. Package-private and
     * static so the shared parity fixture test can assert the exact
     * production rule against the frontend's copy
     * (shared/window-target-parity.json).
     */
    static NavigableMap<LocalDate, Double> cumulativeDenominator(
            List<TargetHistory> histories, LocalDate from, LocalDate to) {
        NavigableMap<LocalDate, Double> byDate = new TreeMap<>();
        double running = 0.0;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            running += dailyEquivalent(histories, d);
            byDate.put(d, running);
        }
        return byDate;
    }

    /** Window target: sum of daily equivalents over the inclusive window. */
    static double windowTarget(List<TargetHistory> histories, LocalDate from, LocalDate to) {
        NavigableMap<LocalDate, Double> byDate = cumulativeDenominator(histories, from, to);
        return byDate.isEmpty() ? 0.0 : byDate.lastEntry().getValue();
    }

    private static double dailyEquivalent(List<TargetHistory> histories, LocalDate date) {
        return TargetHistory.effectiveOn(histories, date)
                .map(h -> dailyEquivalent(h, date))
                .orElse(0.0);
    }

    private static double dailyEquivalent(TargetHistory history, LocalDate date) {
        double target = history.getTargetValue().doubleValue();
        DayOfWeek day = date.getDayOfWeek();
        return switch (history.getPeriod()) {
            case DAY -> target;
            case WEEK -> target / 7.0;
            case WORKWEEK -> (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) ? 0.0 : target / 5.0;
            case WEEKEND -> (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) ? target / 2.0 : 0.0;
            case MONTH -> target / date.lengthOfMonth();
            case YEAR -> target / date.lengthOfYear();
        };
    }

    private LocalDate calculateFromRange(String range, LocalDate endInterval) {
        if (range == null || "all".equalsIgnoreCase(range)) return null;
        return switch (range.toLowerCase()) {
            case "7d" -> endInterval.minusDays(6);
            case "30d" -> endInterval.minusDays(29);
            case "365d" -> endInterval.minusDays(364);
            case "week" -> startOfWeek(endInterval);
            case "year" -> endInterval.withDayOfYear(1);
            default -> null;
        };
    }

    /**
     * Inclusive upper bound of the window. Calendar-aligned ranges ("week",
     * "year") extend to the end of the period so the chart always shows the
     * full grid even on the first day; rolling ranges stay anchored to today.
     */
    private LocalDate calculateToForRange(String range, LocalDate endInterval) {
        if (range == null) return endInterval;
        return switch (range.toLowerCase()) {
            case "week" -> endOfWeek(endInterval);
            case "year" -> endInterval.withDayOfYear(endInterval.lengthOfYear());
            default -> endInterval;
        };
    }

    private LocalDate startOfWeek(LocalDate date) {
        return date.with(DayOfWeek.MONDAY);
    }

    private LocalDate endOfWeek(LocalDate date) {
        return date.with(DayOfWeek.SUNDAY);
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
