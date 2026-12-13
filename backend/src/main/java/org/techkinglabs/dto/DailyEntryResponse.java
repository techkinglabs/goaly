package org.techkinglabs.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DailyEntryResponse(
    Long id,
    Long goalId,
    LocalDate entryDate,
    BigDecimal actualValue,
    BigDecimal targetValue,
    String note,
    Boolean countTowardTarget,
    Long sourceEntryId,
    Long activityMappingId,
    boolean generated
) {}
