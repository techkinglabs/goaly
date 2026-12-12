package org.techkinglabs.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One goal's summed value for one day, from the all-goals chart query. */
public record GoalChartView(
        Long goalId,
        LocalDate entryDate,
        BigDecimal actualValue
) {}
