package org.techkinglabs.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record DailyEntryRequest(
    @NotNull(message = "Goal ID is required") Long goalId,
    @NotNull(message = "Entry date is required") LocalDate entryDate,
    @NotNull(message = "Actual value is required")
    @DecimalMin(value = "0.0", message = "Actual value must not be negative")
    BigDecimal actualValue,
    @Size(max = 1000, message = "Note is too long") String note,
    /**
     * Whether this entry counts toward the mapped target goal. The
     * choice is persisted on the entry, so an explicit {@code false}
     * survives mapping backfill and re-enabling. Null means "no choice
     * in this request": on create under an enabled mapping the entry
     * counts and {@code true} is stored; on update the stored choice
     * is kept.
     */
    Boolean countTowardTarget
) {}
