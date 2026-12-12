package org.techkinglabs.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Updating a goal. Creation uses {@link GoalCreateRequest}, which also
 * requires the initial target; updating never touches target history.
 */
public record GoalRequest(
    @NotBlank(message = "Name is required") String name,
    @NotBlank(message = "Unit is required") String unit,
    Boolean active,
    String description
) {}
