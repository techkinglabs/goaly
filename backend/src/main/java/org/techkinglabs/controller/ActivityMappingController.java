package org.techkinglabs.controller;

import jakarta.validation.Valid;
import org.techkinglabs.dto.ActivityMappingRequest;
import org.techkinglabs.dto.ActivityMappingResponse;
import org.techkinglabs.service.ActivityMappingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Activity Configuration: which source goals count toward which aggregate
 * target goal, from which input metric, with which coefficient.
 */
@RestController
@RequestMapping("/api/activity-mappings")
public class ActivityMappingController {

    private final ActivityMappingService activityMappingService;

    public ActivityMappingController(ActivityMappingService activityMappingService) {
        this.activityMappingService = activityMappingService;
    }

    @GetMapping
    public List<ActivityMappingResponse> getMappings() {
        return activityMappingService.getMappings();
    }

    @PostMapping
    public ResponseEntity<ActivityMappingResponse> createMapping(
            @Valid @RequestBody ActivityMappingRequest request) {
        return ResponseEntity.status(201).body(activityMappingService.createMapping(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ActivityMappingResponse> updateMapping(
            @PathVariable Long id, @Valid @RequestBody ActivityMappingRequest request) {
        return ResponseEntity.ok(activityMappingService.updateMapping(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteMapping(@PathVariable Long id) {
        activityMappingService.deleteMapping(id);
        return ResponseEntity.noContent().build();
    }
}
