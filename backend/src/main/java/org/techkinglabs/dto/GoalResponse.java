package org.techkinglabs.dto;

import java.util.List;

public record GoalResponse(
    Long id,
    String name,
    String unit,
    boolean active,
    boolean manualActive,
    String description,
    List<TargetHistoryResponse> targetHistory,
    List<TagResponse> tags
) {}
