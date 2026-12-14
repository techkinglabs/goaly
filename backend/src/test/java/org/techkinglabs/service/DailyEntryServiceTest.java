package org.techkinglabs.service;

import org.techkinglabs.entity.DailyEntry;
import org.techkinglabs.entity.Goal;
import org.techkinglabs.repository.DailyEntryRepository;
import org.techkinglabs.repository.GoalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DailyEntryServiceTest {

    @Mock
    private DailyEntryRepository dailyEntryRepository;

    @Mock
    private GoalRepository goalRepository;

    @Mock
    private TargetHistoryService targetHistoryService;

    @Mock
    private ActivityMappingService activityMappingService;

    @Mock
    private Clock clock;

    @InjectMocks
    private DailyEntryService dailyEntryService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(clock.getZone()).thenReturn(ZoneId.of("UTC"));
        when(clock.instant()).thenReturn(Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void testCreateDailyEntrySnapshotsEffectiveTarget() {
        DailyEntry entry = new DailyEntry();
        entry.setGoalId(1L);
        entry.setEntryDate(LocalDate.of(2026, 1, 1));
        entry.setActualValue(new BigDecimal("5"));
        entry.setTargetValue(new BigDecimal("8"));

        when(targetHistoryService.getEffectiveTarget(entry.getGoalId(), entry.getEntryDate())).thenReturn(new BigDecimal("12"));
        when(goalRepository.findById(1L)).thenReturn(Optional.of(new Goal(1L, null, null, true, "desc", org.techkinglabs.model.GoalPriority.MEDIUM)));
        when(dailyEntryRepository.save(entry)).thenReturn(entry);

        DailyEntry result = dailyEntryService.createDailyEntry(entry);

        assertEquals(new BigDecimal("12"), result.getTargetValue());
        verify(targetHistoryService).getEffectiveTarget(entry.getGoalId(), entry.getEntryDate());
        verify(dailyEntryRepository).save(entry);
    }

    @Test
    void testCreateDailyEntryDuringPauseHasNullSnapshot() {
        DailyEntry entry = new DailyEntry();
        entry.setGoalId(1L);
        entry.setEntryDate(LocalDate.of(2026, 1, 1));
        entry.setActualValue(new BigDecimal("5"));
        entry.setTargetValue(new BigDecimal("8"));

        // No target covers the date (pause): snapshot must be null,
        // the entry is still accepted.
        when(targetHistoryService.getEffectiveTarget(1L, entry.getEntryDate())).thenReturn(null);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(new Goal(1L, null, null, true, "desc", org.techkinglabs.model.GoalPriority.MEDIUM)));
        when(dailyEntryRepository.save(entry)).thenReturn(entry);

        DailyEntry result = dailyEntryService.createDailyEntry(entry);

        assertNull(result.getTargetValue());
        verify(dailyEntryRepository).save(entry);
    }

    @Test
    void testUpdateDailyEntryAllowsSameDateForDifferentEntry() {
        // Two entries share the same (goal, date) but have different ids. Asking
        // service to "update" id 2 must return 404 because id 2 doesn't exist —
        // we now load by id, so we never silently overwrite an unrelated row.
        DailyEntry moved = new DailyEntry();
        moved.setId(2L);
        moved.setGoalId(1L);
        moved.setEntryDate(LocalDate.of(2026, 1, 1));

        when(dailyEntryRepository.findById(2L)).thenReturn(Optional.empty());

        assertThrows(org.techkinglabs.exception.ResourceNotFoundException.class,
                () -> dailyEntryService.updateDailyEntry(moved.getId(), moved));
    }

    @Test
    void testUpdateDailyEntryAllowsSameDateForSameId() {
        // Value/note edit on the same date: the snapshot taken when the
        // entry was logged (4) is preserved even though the effective
        // target has since changed — it is not recalculated.
        DailyEntry existing = new DailyEntry();
        existing.setId(5L);
        existing.setGoalId(1L);
        existing.setEntryDate(LocalDate.of(2026, 1, 1));
        existing.setTargetValue(new BigDecimal("4"));

        DailyEntry updates = new DailyEntry();
        updates.setId(5L);
        updates.setGoalId(1L);
        updates.setEntryDate(LocalDate.of(2026, 1, 1));
        updates.setActualValue(new BigDecimal("7"));
        updates.setNote("edited");

        when(dailyEntryRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(goalRepository.findById(updates.getGoalId())).thenReturn(Optional.of(new Goal(1L, null, null, true, "desc", org.techkinglabs.model.GoalPriority.MEDIUM)));
        when(dailyEntryRepository.save(existing)).thenReturn(existing);

        DailyEntry result = dailyEntryService.updateDailyEntry(updates.getId(), updates);

        assertEquals(new BigDecimal("4"), result.getTargetValue());
        assertEquals(new BigDecimal("7"), result.getActualValue());
        assertEquals("edited", result.getNote());
        verify(targetHistoryService, never()).getEffectiveTarget(any(), any());
        verify(dailyEntryRepository).save(existing);
    }

    @Test
    void testUpdateSameDateKeepsNullSnapshot() {
        // Logged during a pause (null snapshot); a same-date edit keeps
        // null even if a target covers the date by now. (Healing nulls
        // is TargetHistoryService's job when a target is added, not a
        // side effect of editing the entry value.)
        DailyEntry existing = new DailyEntry();
        existing.setId(6L);
        existing.setGoalId(1L);
        existing.setEntryDate(LocalDate.of(2026, 1, 1));
        existing.setTargetValue(null);

        DailyEntry updates = new DailyEntry();
        updates.setGoalId(1L);
        updates.setEntryDate(LocalDate.of(2026, 1, 1));
        updates.setActualValue(new BigDecimal("7"));

        when(dailyEntryRepository.findById(6L)).thenReturn(Optional.of(existing));
        when(goalRepository.findById(1L)).thenReturn(Optional.of(new Goal(1L, null, null, true, "desc", org.techkinglabs.model.GoalPriority.MEDIUM)));
        when(dailyEntryRepository.save(existing)).thenReturn(existing);

        DailyEntry result = dailyEntryService.updateDailyEntry(6L, updates);

        assertNull(result.getTargetValue());
        verify(targetHistoryService, never()).getEffectiveTarget(any(), any());
    }

    @Test
    void testUpdateDateChangeIntoPauseRecalculatesSnapshotToNull() {
        DailyEntry existing = new DailyEntry();
        existing.setId(8L);
        existing.setGoalId(1L);
        existing.setEntryDate(LocalDate.of(2025, 12, 31));
        existing.setTargetValue(new BigDecimal("4"));

        DailyEntry updates = new DailyEntry();
        updates.setGoalId(1L);
        updates.setEntryDate(LocalDate.of(2026, 1, 1));
        updates.setActualValue(new BigDecimal("7"));

        when(dailyEntryRepository.findById(8L)).thenReturn(Optional.of(existing));
        when(goalRepository.findById(1L)).thenReturn(Optional.of(new Goal(1L, null, null, true, "desc", org.techkinglabs.model.GoalPriority.MEDIUM)));
        // New date is in a pause: no effective target.
        when(targetHistoryService.getEffectiveTarget(1L, LocalDate.of(2026, 1, 1))).thenReturn(null);
        when(dailyEntryRepository.save(existing)).thenReturn(existing);

        DailyEntry result = dailyEntryService.updateDailyEntry(8L, updates);

        assertNull(result.getTargetValue());
        verify(targetHistoryService).getEffectiveTarget(1L, LocalDate.of(2026, 1, 1));
    }

    @Test
    void testUpdateDailyEntryAllowsMoveOntoOccupiedDate() {
        // Multiple entries per goal and day are allowed (the chart sums
        // them), so moving an entry onto a date that already has an entry
        // for the same goal must succeed.
        DailyEntry moving = new DailyEntry();
        moving.setId(10L);
        moving.setGoalId(1L);
        moving.setEntryDate(LocalDate.of(2025, 12, 31));
        moving.setActualValue(new BigDecimal("3"));

        DailyEntry updates = new DailyEntry();
        updates.setId(10L);
        updates.setGoalId(1L);
        updates.setEntryDate(LocalDate.of(2026, 1, 1));
        updates.setActualValue(new BigDecimal("3"));

        when(dailyEntryRepository.findById(10L)).thenReturn(Optional.of(moving));
        when(goalRepository.findById(1L)).thenReturn(Optional.of(new Goal(1L, null, null, true, "desc", org.techkinglabs.model.GoalPriority.MEDIUM)));
        when(targetHistoryService.getEffectiveTarget(1L, LocalDate.of(2026, 1, 1)))
                .thenReturn(new BigDecimal("9"));
        when(dailyEntryRepository.save(moving)).thenReturn(moving);

        DailyEntry result = dailyEntryService.updateDailyEntry(updates.getId(), updates);

        assertEquals(LocalDate.of(2026, 1, 1), result.getEntryDate());
        // Date changed, so the snapshot is recalculated for the new date.
        assertEquals(new BigDecimal("9"), result.getTargetValue());
        verify(dailyEntryRepository).save(moving);
    }

    @Test
    void testUpdateDailyEntryRejectsGoalChange() {
        DailyEntry existing = new DailyEntry();
        existing.setId(7L);
        existing.setGoalId(1L);
        existing.setEntryDate(LocalDate.of(2026, 1, 1));

        DailyEntry updates = new DailyEntry();
        updates.setId(7L);
        updates.setGoalId(2L);  // attempt to relocate
        updates.setEntryDate(LocalDate.of(2026, 1, 1));

        when(dailyEntryRepository.findById(7L)).thenReturn(Optional.of(existing));

        assertThrows(IllegalArgumentException.class,
                () -> dailyEntryService.updateDailyEntry(updates.getId(), updates));
    }

    @Test
    void testCreateDailyEntryAcceptsLocalTodayShortlyAfterMidnight() {
        // 23:30 UTC on 1 January is already 2 January in Bratislava. With a
        // UTC clock the entry below would be rejected as being in the future.
        Clock bratislavaClock = Clock.fixed(
                Instant.parse("2026-01-01T23:30:00Z"), ZoneId.of("Europe/Bratislava"));
        DailyEntryService service = new DailyEntryService(
                dailyEntryRepository, goalRepository, bratislavaClock, targetHistoryService, activityMappingService);

        DailyEntry entry = new DailyEntry();
        entry.setGoalId(1L);
        entry.setEntryDate(LocalDate.of(2026, 1, 2));
        entry.setActualValue(new BigDecimal("5"));

        when(goalRepository.findById(1L)).thenReturn(Optional.of(new Goal(1L, null, null, true, "desc", org.techkinglabs.model.GoalPriority.MEDIUM)));
        when(targetHistoryService.getEffectiveTarget(1L, entry.getEntryDate())).thenReturn(new BigDecimal("9"));
        when(dailyEntryRepository.save(entry)).thenReturn(entry);

        DailyEntry result = service.createDailyEntry(entry);

        assertEquals(LocalDate.of(2026, 1, 2), result.getEntryDate());

        DailyEntry future = new DailyEntry();
        future.setGoalId(1L);
        future.setEntryDate(LocalDate.of(2026, 1, 3));
        future.setActualValue(new BigDecimal("5"));

        assertThrows(IllegalArgumentException.class, () -> service.createDailyEntry(future));
    }

    @Test
    void testGetEntriesPageRejectsInvalidPagingAndSort() {
        assertThrows(IllegalArgumentException.class,
                () -> dailyEntryService.getEntriesPage(null, null, null, -1, 20, "entryDate", false));
        assertThrows(IllegalArgumentException.class,
                () -> dailyEntryService.getEntriesPage(null, null, null, 0, 0, "entryDate", false));
        assertThrows(IllegalArgumentException.class,
                () -> dailyEntryService.getEntriesPage(null, null, null, 0, 101, "entryDate", false));
        assertThrows(IllegalArgumentException.class,
                () -> dailyEntryService.getEntriesPage(null, null, null, 0, 20, "note; DROP TABLE", false));
        assertThrows(IllegalArgumentException.class,
                () -> dailyEntryService.getEntriesPage(null,
                        LocalDate.of(2026, 1, 2), LocalDate.of(2026, 1, 1), 0, 20, "entryDate", false));
    }

    @Test
    void testGeneratedEntryCannotBeEditedOrDeletedDirectly() {
        DailyEntry generated = new DailyEntry();
        generated.setId(9L);
        generated.setGoalId(2L);
        generated.setEntryDate(LocalDate.of(2026, 1, 1));
        generated.setSourceEntryId(5L);
        generated.setActivityMappingId(3L);

        DailyEntry updates = new DailyEntry();
        updates.setGoalId(2L);
        updates.setEntryDate(LocalDate.of(2026, 1, 1));
        updates.setActualValue(new BigDecimal("10"));

        when(dailyEntryRepository.findById(9L)).thenReturn(Optional.of(generated));

        IllegalArgumentException edit = assertThrows(IllegalArgumentException.class,
                () -> dailyEntryService.updateDailyEntry(9L, updates));
        assertTrue(edit.getMessage().contains("edit the source entry"));
        assertThrows(IllegalArgumentException.class,
                () -> dailyEntryService.deleteDailyEntry(9L));
        verify(dailyEntryRepository, never()).delete(any(DailyEntry.class));
    }

    @Test
    void testCreateUpdateDeleteDelegateProjection() {
        DailyEntry entry = new DailyEntry();
        entry.setId(5L);
        entry.setGoalId(1L);
        entry.setEntryDate(LocalDate.of(2026, 1, 1));
        entry.setActualValue(new BigDecimal("300"));
        entry.setNote("30 min");

        when(goalRepository.findById(1L)).thenReturn(Optional.of(new Goal(1L, null, null, true, "desc", org.techkinglabs.model.GoalPriority.MEDIUM)));
        when(targetHistoryService.getEffectiveTarget(1L, entry.getEntryDate())).thenReturn(new BigDecimal("9"));
        when(dailyEntryRepository.save(entry)).thenReturn(entry);
        when(dailyEntryRepository.findById(5L)).thenReturn(Optional.of(entry));

        dailyEntryService.createDailyEntry(entry, null);
        verify(activityMappingService).onEntryCreated(entry, null);

        dailyEntryService.updateDailyEntry(5L, entry, false);
        verify(activityMappingService).onEntryUpdated(entry, false);
        assertEquals("30 min", entry.getNote());

        dailyEntryService.deleteDailyEntry(5L);
        verify(activityMappingService).onEntryDeleted(entry);
        verify(dailyEntryRepository).delete(entry);
    }

    @Test
    void testGetTotalsByGoalValidatesWeekFrom() {
        // Clock is fixed at Thu 2026-01-01 in setUp.
        // Not a Monday.
        IllegalArgumentException notMonday = assertThrows(IllegalArgumentException.class,
                () -> dailyEntryService.getTotalsByGoal(LocalDate.of(2025, 12, 30)));
        assertTrue(notMonday.getMessage().contains("Monday"));
        // A future Monday.
        IllegalArgumentException future = assertThrows(IllegalArgumentException.class,
                () -> dailyEntryService.getTotalsByGoal(LocalDate.of(2026, 1, 5)));
        assertTrue(future.getMessage().contains("future"));
        // Missing.
        assertThrows(IllegalArgumentException.class,
                () -> dailyEntryService.getTotalsByGoal(null));
        verify(dailyEntryRepository, never()).findTotalsByGoal(any(), any());

        // Monday of the current week is accepted and delegated with
        // today as the inclusive week end.
        when(dailyEntryRepository.findTotalsByGoal(
                LocalDate.of(2025, 12, 29), LocalDate.of(2026, 1, 1)))
                .thenReturn(List.of());
        assertEquals(List.of(), dailyEntryService.getTotalsByGoal(LocalDate.of(2025, 12, 29)));
        verify(dailyEntryRepository).findTotalsByGoal(
                LocalDate.of(2025, 12, 29), LocalDate.of(2026, 1, 1));
    }
}
