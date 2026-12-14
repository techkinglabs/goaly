package org.techkinglabs.mapper;

import org.techkinglabs.dto.GoalResponse;
import org.techkinglabs.dto.GoalCreateRequest;
import org.techkinglabs.dto.GoalRequest;
import org.techkinglabs.dto.TagResponse;
import org.techkinglabs.dto.TargetHistoryResponse;
import org.techkinglabs.entity.Tag;
import org.techkinglabs.entity.Goal;
import org.techkinglabs.entity.TargetHistory;
import org.techkinglabs.model.GoalPriority;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

public class GoalMapper {
    /**
     * {@code active} in the response is derived: the manual flag AND a
     * target covering {@code today}. A goal whose last target ended
     * (explicit validTo in the past, no successor) or that is in a
     * pause gap therefore shows as inactive, and adding a target
     * covering today reactivates it. A target starting tomorrow does
     * not make the goal active today. {@code manualActive} carries the
     * stored flag itself, so edit forms can seed the manual switch
     * without archiving a merely paused goal on save.
     */
    public static GoalResponse toResponse(Goal goal, List<TargetHistory> targetHistory, LocalDate today) {
        return toResponse(goal, targetHistory, today, List.of());
    }

    public static GoalResponse toResponse(Goal goal, List<TargetHistory> targetHistory, LocalDate today, List<Tag> tags) {
        if (goal == null) return null;
        List<TargetHistoryResponse> history = List.of();
        if (targetHistory != null) {
            history = targetHistory.stream()
                    .map(GoalMapper::toTargetHistoryResponse)
                    .collect(Collectors.toList());
        }
        return new GoalResponse(
            goal.getId(),
            goal.getName(),
            goal.getUnit(),
            goal.isEffectivelyActive(targetHistory, today),
            goal.isActive(),
            goal.getDescription(),
            // Never null in the database (V9); the fallback only covers
            // an in-memory goal whose priority was explicitly nulled.
            goal.getPriority() != null ? goal.getPriority() : GoalPriority.MEDIUM,
            history,
            tags == null ? List.of() : tags.stream().map(t -> new TagResponse(t.getId(), t.getName(), t.getColor())).toList()
        );
    }

    public static TargetHistoryResponse toTargetHistoryResponse(TargetHistory history) {
        if (history == null) return null;
        return new TargetHistoryResponse(
            history.getId(),
            history.getGoalId(),
            history.getValidFrom(),
            history.getValidTo(),
            history.getTargetValue(),
            history.getPeriod()
        );
    }

    public static Goal toEntity(GoalCreateRequest request) {
        if (request == null) return null;
        Goal goal = new Goal();
        goal.setName(request.name());
        goal.setUnit(request.unit());
        goal.setActive(request.active() != null ? request.active() : true);
        goal.setDescription(request.description());
        // Absent/null priority on create defaults to MEDIUM.
        goal.setPriority(request.priority() != null ? request.priority() : GoalPriority.MEDIUM);
        return goal;
    }

    public static void updateEntityFromRequest(GoalRequest request, Goal goal) {
        if (request == null || goal == null) return;
        goal.setName(request.name());
        goal.setUnit(request.unit());
        if (request.active() != null) {
            goal.setActive(request.active());
        }
        goal.setDescription(request.description());
        // Absent/null priority on update preserves the stored value:
        // a client that does not know about priority must not reset
        // a HIGH goal to the MEDIUM default.
        if (request.priority() != null) {
            goal.setPriority(request.priority());
        }
    }
}
