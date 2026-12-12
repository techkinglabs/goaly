package org.techkinglabs.dto;

import java.math.BigDecimal;

/** Sum of actual values for one goal and date range. */
public record EntrySummaryResponse(BigDecimal total) {
}
