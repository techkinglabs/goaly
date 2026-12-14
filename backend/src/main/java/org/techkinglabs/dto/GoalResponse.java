package org.techkinglabs.dto;

import java.util.List;
import org.techkinglabs.model.GoalPriority;

public record GoalResponse(
    Long id,
    String name,
    String unit,
    boolean active,
    boolean manualActive,
    String description,
    GoalPriority priority,
    List<TargetHistoryResponse> targetHistory,
    List<TagResponse> tags
) {}
