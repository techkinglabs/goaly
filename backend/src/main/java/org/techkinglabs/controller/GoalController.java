package org.techkinglabs.controller;

import jakarta.validation.Valid;
import org.techkinglabs.dto.GoalCreateRequest;
import org.techkinglabs.dto.GoalRequest;
import org.techkinglabs.dto.GoalResponse;
import org.techkinglabs.dto.TargetHistoryRequest;
import org.techkinglabs.dto.TargetHistoryResponse;
import org.techkinglabs.entity.Goal;
import org.techkinglabs.entity.TargetHistory;
import org.techkinglabs.exception.GoalNotFoundException;
import org.techkinglabs.mapper.GoalMapper;
import org.techkinglabs.service.GoalService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.techkinglabs.entity.Tag;
import org.techkinglabs.service.TagService;
import org.techkinglabs.service.TargetHistoryService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/goals")
public class GoalController {

    private final GoalService goalService;
    private final TargetHistoryService targetHistoryService;
    private final TagService tagService;
    private final Clock clock;

    public GoalController(GoalService goalService, TargetHistoryService targetHistoryService, TagService tagService, Clock clock) {
        this.goalService = goalService;
        this.targetHistoryService = targetHistoryService;
        this.tagService = tagService;
        this.clock = clock;
    }

    @GetMapping
    public List<GoalResponse> getAllGoals(@RequestParam(required = false) Boolean active) {
        List<Goal> goals = goalService.getGoals(active);
        List<Long> goalIds = goals.stream().map(Goal::getId).toList();
        Map<Long, List<TargetHistory>> histories = targetHistoryService.getTargetHistoryByGoalIds(goalIds);
        Map<Long, List<Tag>> tags = tagService.getTagsByGoalIds(goalIds);
        LocalDate today = LocalDate.now(clock);
        return goals.stream()
                .map(g -> GoalMapper.toResponse(g, histories.get(g.getId()), today, tags.get(g.getId())))
                .collect(Collectors.toList());
    }

    @GetMapping("/{id}")
    public ResponseEntity<GoalResponse> getGoalById(@PathVariable Long id) {
        return goalService.getGoalById(id)
                .map(goal -> ResponseEntity.ok(GoalMapper.toResponse(goal, targetHistoryService.getTargetHistory(goal.getId()), LocalDate.now(clock), tagService.getTagsForGoal(goal.getId()))))
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<GoalResponse> createGoal(@RequestBody @Valid GoalCreateRequest goalRequest) {
        Goal goal = GoalMapper.toEntity(goalRequest);
        Goal createdGoal = goalService.createGoal(goal, goalRequest.initialTargetValue(), goalRequest.initialPeriod(), goalRequest.tagIds());
        return ResponseEntity.status(201).body(GoalMapper.toResponse(createdGoal, targetHistoryService.getTargetHistory(createdGoal.getId()), LocalDate.now(clock), tagService.getTagsForGoal(createdGoal.getId())));
    }

    @PutMapping("/{id}")
    public ResponseEntity<GoalResponse> updateGoal(@PathVariable Long id, @RequestBody @Valid GoalRequest goalRequest) {
        Goal goal = goalService.getGoalById(id).orElseThrow(() -> new GoalNotFoundException(id));
        GoalMapper.updateEntityFromRequest(goalRequest, goal);
        Goal updatedGoal = goalService.updateGoal(goal, goalRequest.tagIds());
        return ResponseEntity.ok(GoalMapper.toResponse(updatedGoal, targetHistoryService.getTargetHistory(updatedGoal.getId()), LocalDate.now(clock), tagService.getTagsForGoal(updatedGoal.getId())));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteGoal(@PathVariable Long id) {
        goalService.deleteGoal(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/target")
    public ResponseEntity<TargetHistoryResponse> addTargetHistory(
            @PathVariable Long id,
            @Valid @RequestBody TargetHistoryRequest targetHistoryRequest)  {
        TargetHistory history = targetHistoryService.addTargetHistory(id, targetHistoryRequest.validFrom(), targetHistoryRequest.validTo(), targetHistoryRequest.targetValue(), targetHistoryRequest.period(), targetHistoryRequest.relinkPrevious());
        return ResponseEntity.status(201).body(GoalMapper.toTargetHistoryResponse(history));
    }

    @GetMapping("/{id}/target")
    public List<TargetHistoryResponse> getTargetHistory(@PathVariable Long id) {
        return targetHistoryService.getTargetHistory(id).stream()
                .map(GoalMapper::toTargetHistoryResponse)
                .collect(Collectors.toList());
    }

    @PutMapping("/{id}/target/{historyId}")
    public ResponseEntity<TargetHistoryResponse> updateTargetHistory(
            @PathVariable Long id,
            @PathVariable Long historyId,
            @Valid @RequestBody TargetHistoryRequest targetHistoryRequest) {
        TargetHistory history = targetHistoryService.updateTargetHistory(id, historyId, targetHistoryRequest.validFrom(), targetHistoryRequest.validTo(), targetHistoryRequest.targetValue(), targetHistoryRequest.period(), targetHistoryRequest.relinkPrevious());
        return ResponseEntity.ok(GoalMapper.toTargetHistoryResponse(history));
    }

    @DeleteMapping("/{id}/target/{historyId}")
    public ResponseEntity<Void> deleteTargetHistory(@PathVariable Long id, @PathVariable Long historyId) {
        targetHistoryService.deleteTargetHistory(id, historyId);
        return ResponseEntity.noContent().build();
    }
}
