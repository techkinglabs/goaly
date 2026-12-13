package org.techkinglabs.controller;

import jakarta.validation.Valid;
import org.techkinglabs.dto.DailyEntryRequest;
import org.techkinglabs.dto.DailyEntryResponse;
import org.techkinglabs.dto.EntrySummaryResponse;
import org.techkinglabs.dto.EntryTotalsResponse;
import org.techkinglabs.dto.PageResponse;
import org.techkinglabs.entity.DailyEntry;
import org.techkinglabs.exception.ResourceNotFoundException;
import org.techkinglabs.mapper.DailyEntryMapper;
import org.techkinglabs.service.DailyEntryService;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/entries")
@Validated
public class DailyEntryController {

    private final DailyEntryService dailyEntryService;

    public DailyEntryController(DailyEntryService dailyEntryService) {
        this.dailyEntryService = dailyEntryService;
    }

    /**
     * One page of entries, newest first by default. The client requests
     * only the page it displays; filtering and sorting run in the database.
     */
    @GetMapping
    public PageResponse<DailyEntryResponse> getEntries(
            @RequestParam(required = false) Long goalId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "entryDate") String sortField,
            @RequestParam(defaultValue = "desc") String sortDirection) {
        boolean ascending = switch (sortDirection.toLowerCase()) {
            case "asc" -> true;
            case "desc" -> false;
            default -> throw new IllegalArgumentException("sortDirection must be asc or desc");
        };
        return PageResponse.from(dailyEntryService
                .getEntriesPage(goalId, dateFrom, dateTo, page, size, sortField, ascending)
                .map(DailyEntryMapper::toResponse));
    }

    /** All-time and current-week sums per goal, for the goal list. */
    @GetMapping("/totals")
    public List<EntryTotalsResponse> getTotals(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekFrom) {
        return dailyEntryService.getTotalsByGoal(weekFrom);
    }

    /** Sum of actual values for one goal and date range, for goal stats. */
    @GetMapping("/summary")
    public EntrySummaryResponse getSummary(
            @RequestParam Long goalId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return new EntrySummaryResponse(dailyEntryService.getSummary(goalId, from, to));
    }

    @GetMapping("/{id}")
    public ResponseEntity<DailyEntryResponse> getEntryById(@PathVariable Long id) {
        return dailyEntryService.getEntryById(id)
                .map(entry -> ResponseEntity.ok(DailyEntryMapper.toResponse(entry)))
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<DailyEntryResponse> createEntry(@Valid @RequestBody DailyEntryRequest request) {
        DailyEntry entry = DailyEntryMapper.toEntity(request);
        DailyEntry createdEntry = dailyEntryService.createDailyEntry(entry, request.countTowardTarget());
        return ResponseEntity.status(201).body(DailyEntryMapper.toResponse(createdEntry));
    }

    @PutMapping("/{id}")
    public ResponseEntity<DailyEntryResponse> updateEntry(@PathVariable Long id, @Valid @RequestBody DailyEntryRequest request) {
        DailyEntry updatedEntry = dailyEntryService.updateDailyEntry(
                id, DailyEntryMapper.toEntity(request), request.countTowardTarget());
        return ResponseEntity.ok(DailyEntryMapper.toResponse(updatedEntry));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteEntry(@PathVariable Long id) {
        dailyEntryService.deleteDailyEntry(id);
        return ResponseEntity.noContent().build();
    }
}
