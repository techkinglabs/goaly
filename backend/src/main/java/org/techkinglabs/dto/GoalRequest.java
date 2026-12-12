package org.techkinglabs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Updating a goal. Creation uses {@link GoalCreateRequest}, which also
 * requires the initial target; updating never touches target history.
 */
public record GoalRequest(
    @NotBlank(message = "Name is required") @Size(max = 255, message = "Name is too long") String name,
    @NotBlank(message = "Unit is required") @Size(max = 255, message = "Unit is too long") String unit,
    Boolean active,
    @Size(max = 255, message = "Description is too long") String description
) {}
