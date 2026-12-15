package org.techkinglabs.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ActivityMappingResponse(
    Long id,
    Long sourceGoalId,
    Long targetGoalId,
    BigDecimal coefficient,
    LocalDate validFrom,
    boolean enabled,
    long generatedCount,
    String description
) {}
