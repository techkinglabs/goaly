package org.techkinglabs.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record ActivityMappingRequest(
    @NotNull(message = "Source goal ID is required") Long sourceGoalId,
    @NotNull(message = "Target goal ID is required") Long targetGoalId,
    @NotNull(message = "Coefficient is required")
    @Positive(message = "Coefficient must be positive") BigDecimal coefficient,
    @NotNull(message = "Valid from is required") LocalDate validFrom,
    Boolean enabled,
    Boolean applyToExisting,
    /** Null on update keeps the stored text; blank clears it. */
    @Size(max = 1000, message = "Description is too long") String description
) {}
