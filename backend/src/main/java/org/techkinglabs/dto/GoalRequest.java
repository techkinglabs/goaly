package org.techkinglabs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.techkinglabs.model.GoalPriority;

/**
 * Updating a goal. Creation uses {@link GoalCreateRequest}, which also
 * requires the initial target; updating never touches target history.
 * {@code tagIds} null means "leave tags unchanged" (so a client that
 * does not know about tags cannot wipe them); an empty list clears all
 * tags; a non-empty list replaces the whole set. {@code priority} null
 * likewise leaves the stored priority unchanged; an explicit value
 * replaces it.
 */
public record GoalRequest(
    @NotBlank(message = "Name is required") @Size(max = 255, message = "Name is too long") String name,
    @NotBlank(message = "Unit is required") @Size(max = 255, message = "Unit is too long") String unit,
    Boolean active,
    @Size(max = 255, message = "Description is too long") String description,
    List<@NotNull @Positive Long> tagIds,
    GoalPriority priority
) {}
