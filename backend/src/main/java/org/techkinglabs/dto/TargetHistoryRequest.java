package org.techkinglabs.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.techkinglabs.model.Period;
import java.math.BigDecimal;
import java.time.LocalDate;

public record TargetHistoryRequest(
    @NotNull LocalDate validFrom,
    LocalDate validTo,
    @NotNull @Positive(message = "Target value must be positive") BigDecimal targetValue,
    @NotNull Period period,
    // null = true: end the previous target the day before this one
    // starts. false preserves the previous explicit validTo, leaving
    // a pause gap between the two targets.
    Boolean relinkPrevious
) {}