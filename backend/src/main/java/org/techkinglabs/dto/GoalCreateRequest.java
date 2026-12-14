package org.techkinglabs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;
import org.techkinglabs.model.GoalPriority;
import org.techkinglabs.validation.MaxDecimalPlaces;
import org.techkinglabs.model.Period;
import java.math.BigDecimal;

/**
 * Creating a goal requires an initial target: value and period together.
 * A goal without a target is not valid, and a half-specified target must
 * be rejected instead of silently dropped.
 */
public record GoalCreateRequest(
    @NotBlank(message = "Name is required") @Size(max = 255, message = "Name is too long") String name,
    @NotBlank(message = "Unit is required") @Size(max = 255, message = "Unit is too long") String unit,
    Boolean active,
    @Size(max = 255, message = "Description is too long") String description,
    @NotNull(message = "Initial target value is required")
    @Positive(message = "Initial target value must be positive")
    @MaxDecimalPlaces(value = 2, message = "Initial target value must have at most 2 decimal places")
    BigDecimal initialTargetValue,
    @NotNull(message = "Initial target period is required") Period initialPeriod,
    // Optional: tags to assign at creation. Null/absent means none.
    List<@NotNull @Positive Long> tagIds,
    // Optional: null/absent defaults to MEDIUM. An unknown value is
    // rejected as 400 by enum deserialization, like initialPeriod.
    GoalPriority priority
) {}
