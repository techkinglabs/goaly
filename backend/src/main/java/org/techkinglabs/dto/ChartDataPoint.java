package org.techkinglabs.dto;

import java.util.Map;

public record ChartDataPoint(
        String label,
        Map<Long, Double> goals,           // daily progress percentage of windowTargets
        Map<Long, Double> totals,          // cumulative progress percentage of windowTargets
        Map<Long, Double> targets,         // effective period target on this date (0 when paused)
        Map<Long, Double> idealPaths,      // cumulative daily-equivalent denominator through this date, % of windowTargets
        Map<Long, Double> cumulativeRaw,   // cumulative actual value (raw, pause entries included)
        Map<Long, Double> dailyRaw,        // daily actual value (raw, pause entries included)
        Map<Long, Double> windowTargets    // fixed per-goal denominator for the whole window (same on every point)
) {}
