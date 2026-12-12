package org.techkinglabs.dto;

import java.math.BigDecimal;

/** Per-goal entry sums, so the goal list needs no entry rows at all. */
public record EntryTotalsResponse(
        Long goalId,
        BigDecimal total,
        BigDecimal weekTotal
) {
}
