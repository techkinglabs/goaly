package org.techkinglabs.service;

import org.techkinglabs.entity.DailyEntry;
import org.techkinglabs.entity.Goal;
import org.techkinglabs.entity.TargetHistory;
import org.techkinglabs.model.Period;
import org.techkinglabs.repository.DailyEntryRepository;
import org.techkinglabs.repository.GoalRepository;
import org.techkinglabs.repository.TargetHistoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TargetHistoryServiceTest {

    @Mock
    private TargetHistoryRepository targetHistoryRepository;

    @Mock
    private GoalRepository goalRepository;

    @Mock
    private DailyEntryRepository dailyEntryRepository;

    @InjectMocks
    private TargetHistoryService targetHistoryService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        Goal goal = new Goal();
        goal.setId(1L);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(goal));
        when(targetHistoryRepository.save(any(TargetHistory.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(dailyEntryRepository.findByGoalIdAndTargetValueIsNull(1L)).thenReturn(List.of());
    }

    private TargetHistory history(Long id, String from, String to) {
        TargetHistory h = new TargetHistory();
        h.setId(id);
        h.setGoalId(1L);
        h.setValidFrom(LocalDate.parse(from));
        h.setValidTo(to == null ? null : LocalDate.parse(to));
        h.setTargetValue(new BigDecimal("5"));
        h.setPeriod(Period.WEEK);
        return h;
    }

    private DailyEntry entry(String date, String snapshot) {
        DailyEntry e = new DailyEntry();
        e.setGoalId(1L);
        e.setEntryDate(LocalDate.parse(date));
        e.setActualValue(new BigDecimal("3"));
        e.setTargetValue(snapshot == null ? null : new BigDecimal(snapshot));
        return e;
    }

    @Test
    void addRejectsValidToBeforeValidFrom() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> targetHistoryService.addTargetHistory(1L, LocalDate.of(2026, 1, 10),
                        LocalDate.of(2026, 1, 1), new BigDecimal("5"), Period.WEEK));
        assertTrue(ex.getMessage().contains("validTo"));
        verify(targetHistoryRepository, never()).save(any());
    }

    @Test
    void addRelinksPreviousByDefault() {
        TargetHistory previous = history(1L, "2026-01-01", null);
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(previous));

        TargetHistory result = targetHistoryService.addTargetHistory(1L, LocalDate.of(2026, 2, 1),
                null, new BigDecimal("7"), Period.WEEK, null);

        assertEquals(LocalDate.of(2026, 1, 31), previous.getValidTo());
        assertNull(result.getValidTo());
    }

    @Test
    void addWithoutRelinkPreservesExplicitValidToAndPauseGap() {
        TargetHistory previous = history(1L, "2026-01-01", "2026-01-31");
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(previous));

        targetHistoryService.addTargetHistory(1L, LocalDate.of(2026, 3, 1),
                null, new BigDecimal("7"), Period.WEEK, false);

        // February is a pause: previous end date untouched.
        assertEquals(LocalDate.of(2026, 1, 31), previous.getValidTo());
    }

    @Test
    void addWithoutRelinkRejectsOpenEndedPrevious() {
        TargetHistory previous = history(1L, "2026-01-01", null);
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(previous));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> targetHistoryService.addTargetHistory(1L, LocalDate.of(2026, 2, 1),
                        null, new BigDecimal("7"), Period.WEEK, false));
        assertTrue(ex.getMessage().contains("relinkPrevious"));
        assertNull(previous.getValidTo());
    }

    @Test
    void addWithoutRelinkRejectsOverlappingPrevious() {
        TargetHistory previous = history(1L, "2026-01-01", "2026-02-15");
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(previous));

        assertThrows(IllegalArgumentException.class,
                () -> targetHistoryService.addTargetHistory(1L, LocalDate.of(2026, 2, 1),
                        null, new BigDecimal("7"), Period.WEEK, false));
    }

    @Test
    void addRejectsExplicitValidToOverlappingNext() {
        TargetHistory next = history(2L, "2026-03-01", null);
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(next));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> targetHistoryService.addTargetHistory(1L, LocalDate.of(2026, 2, 1),
                        LocalDate.of(2026, 3, 15), new BigDecimal("7"), Period.WEEK, true));
        assertTrue(ex.getMessage().contains("overlaps"));
    }

    @Test
    void addCapsOpenEndedBeforeNext() {
        TargetHistory next = history(2L, "2026-03-01", null);
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(next));

        TargetHistory result = targetHistoryService.addTargetHistory(1L, LocalDate.of(2026, 2, 1),
                null, new BigDecimal("7"), Period.WEEK, true);

        assertEquals(LocalDate.of(2026, 2, 28), result.getValidTo());
    }

    @Test
    void addAtExistingValidFromEditsInPlaceKeepingValidTo() {
        TargetHistory existing = history(2L, "2026-01-05", "2026-01-31");
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(existing));

        TargetHistory result = targetHistoryService.addTargetHistory(1L, LocalDate.of(2026, 1, 5),
                null, new BigDecimal("7"), Period.WEEK, null);

        assertSame(existing, result);
        assertEquals(new BigDecimal("7"), result.getTargetValue());
        assertEquals(LocalDate.of(2026, 1, 31), result.getValidTo());
    }

    @Test
    void updatePreservesExplicitValidTo() {
        TargetHistory h = history(3L, "2026-01-10", null);
        when(targetHistoryRepository.findById(3L)).thenReturn(Optional.of(h));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(h));

        TargetHistory result = targetHistoryService.updateTargetHistory(1L, 3L,
                LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 31),
                new BigDecimal("5"), Period.WEEK, false);

        // No blanket relink overwriting the explicit end date.
        assertEquals(LocalDate.of(2026, 1, 31), result.getValidTo());
    }

    @Test
    void updateWithRelinkPreservesExplicitPauseGap() {
        // Regression: the edit form sends relinkPrevious=true by
        // default, so editing only the value of a target that follows
        // a pause must not silently extend the previous record over
        // the gap and erase the pause.
        TargetHistory previous = history(1L, "2026-01-01", "2026-01-05");
        TargetHistory h = history(3L, "2026-02-01", null);
        when(targetHistoryRepository.findById(3L)).thenReturn(Optional.of(h));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L))
                .thenReturn(List.of(previous, h));

        targetHistoryService.updateTargetHistory(1L, 3L, LocalDate.of(2026, 2, 1),
                null, new BigDecimal("9"), Period.WEEK, true);

        assertEquals(LocalDate.of(2026, 1, 5), previous.getValidTo());
        assertEquals(new BigDecimal("9"), h.getTargetValue());
    }

    @Test
    void addWithRelinkPreservesExplicitPauseGap() {
        TargetHistory previous = history(1L, "2026-01-01", "2026-01-31");
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(previous));

        targetHistoryService.addTargetHistory(1L, LocalDate.of(2026, 3, 1),
                null, new BigDecimal("7"), Period.WEEK, true);

        assertEquals(LocalDate.of(2026, 1, 31), previous.getValidTo());
    }

    @Test
    void updateWithRelinkEndsOpenEndedPreviousDayBefore() {
        TargetHistory previous = history(1L, "2026-01-01", null);
        TargetHistory h = history(3L, "2026-02-01", null);
        when(targetHistoryRepository.findById(3L)).thenReturn(Optional.of(h));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L))
                .thenReturn(List.of(previous, h));

        targetHistoryService.updateTargetHistory(1L, 3L, LocalDate.of(2026, 2, 1),
                null, new BigDecimal("5"), Period.WEEK, true);

        assertEquals(LocalDate.of(2026, 1, 31), previous.getValidTo());
    }

    @Test
    void updateWithRelinkShortensOverlappingPrevious() {
        TargetHistory previous = history(1L, "2026-01-01", "2026-02-15");
        TargetHistory h = history(3L, "2026-02-01", null);
        when(targetHistoryRepository.findById(3L)).thenReturn(Optional.of(h));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L))
                .thenReturn(List.of(previous, h));

        targetHistoryService.updateTargetHistory(1L, 3L, LocalDate.of(2026, 2, 1),
                null, new BigDecimal("5"), Period.WEEK, true);

        assertEquals(LocalDate.of(2026, 1, 31), previous.getValidTo());
    }

    @Test
    void updateWithoutRelinkKeepsPauseGap() {
        TargetHistory previous = history(1L, "2026-01-01", "2026-01-05");
        TargetHistory h = history(3L, "2026-02-01", null);
        when(targetHistoryRepository.findById(3L)).thenReturn(Optional.of(h));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L))
                .thenReturn(List.of(previous, h));

        targetHistoryService.updateTargetHistory(1L, 3L, LocalDate.of(2026, 2, 1),
                null, new BigDecimal("5"), Period.WEEK, false);

        assertEquals(LocalDate.of(2026, 1, 5), previous.getValidTo());
    }

    @Test
    void updateRejectsOverlapBothSides() {
        TargetHistory previous = history(1L, "2026-01-01", "2026-01-31");
        TargetHistory h = history(3L, "2026-02-01", "2026-02-28");
        TargetHistory next = history(4L, "2026-03-01", null);
        when(targetHistoryRepository.findById(3L)).thenReturn(Optional.of(h));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L))
                .thenReturn(List.of(previous, h, next));

        // Moving into the previous range without relink.
        assertThrows(IllegalArgumentException.class,
                () -> targetHistoryService.updateTargetHistory(1L, 3L, LocalDate.of(2026, 1, 15),
                        LocalDate.of(2026, 2, 28), new BigDecimal("5"), Period.WEEK, false));
        // Extending validTo into the next record.
        assertThrows(IllegalArgumentException.class,
                () -> targetHistoryService.updateTargetHistory(1L, 3L, LocalDate.of(2026, 2, 1),
                        LocalDate.of(2026, 3, 15), new BigDecimal("5"), Period.WEEK, false));
        // Same validFrom as another record.
        assertThrows(IllegalArgumentException.class,
                () -> targetHistoryService.updateTargetHistory(1L, 3L, LocalDate.of(2026, 3, 1),
                        null, new BigDecimal("5"), Period.WEEK, true));
    }

    @Test
    void deleteLeavesGapWithoutRelinkingNeighbours() {
        TargetHistory previous = history(1L, "2026-01-01", "2026-01-31");
        TargetHistory current = history(2L, "2026-02-01", "2026-02-28");
        when(targetHistoryRepository.findById(2L)).thenReturn(Optional.of(current));

        targetHistoryService.deleteTargetHistory(1L, 2L);

        verify(targetHistoryRepository).delete(current);
        verify(targetHistoryRepository, never()).save(any());
        verify(targetHistoryRepository, never()).saveAll(any());
        assertEquals(LocalDate.of(2026, 1, 31), previous.getValidTo());
    }

    @Test
    void effectiveTargetIsNullDuringPauseAndAfterEnd() {
        TargetHistory ended = history(1L, "2026-01-01", "2026-01-31");
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L))
                .thenReturn(List.of(ended));

        assertEquals(new BigDecimal("5"),
                targetHistoryService.getEffectiveTarget(1L, LocalDate.of(2026, 1, 15)));
        assertNull(targetHistoryService.getEffectiveTarget(1L, LocalDate.of(2026, 2, 15)));
        assertNull(targetHistoryService.getEffectiveTarget(1L, LocalDate.of(2025, 12, 15)));
    }

    @Test
    void addTargetHealsNullSnapshotFromPause() {
        TargetHistory previous = history(1L, "2026-01-01", "2026-01-31");
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(previous));
        DailyEntry paused = entry("2026-02-15", null);
        when(dailyEntryRepository.findByGoalIdAndTargetValueIsNull(1L)).thenReturn(List.of(paused));

        targetHistoryService.addTargetHistory(1L, LocalDate.of(2026, 2, 1),
                null, new BigDecimal("7"), Period.WEEK, false);

        assertEquals(new BigDecimal("7"), paused.getTargetValue());
        verify(dailyEntryRepository).save(paused);
    }

    @Test
    void updateTargetHealsNullSnapshotNowCovered() {
        TargetHistory february = history(2L, "2026-02-01", "2026-02-28");
        when(targetHistoryRepository.findById(2L)).thenReturn(Optional.of(february));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(february));
        DailyEntry march = entry("2026-03-15", null);
        when(dailyEntryRepository.findByGoalIdAndTargetValueIsNull(1L)).thenReturn(List.of(march));

        targetHistoryService.updateTargetHistory(1L, 2L, LocalDate.of(2026, 2, 1),
                LocalDate.of(2026, 3, 31), new BigDecimal("5"), Period.WEEK, false);

        assertEquals(new BigDecimal("5"), march.getTargetValue());
    }

    @Test
    void nonNullSnapshotNeverChangesWhenTargetEdited() {
        TargetHistory february = history(2L, "2026-02-01", null);
        when(targetHistoryRepository.findById(2L)).thenReturn(Optional.of(february));
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(february));
        DailyEntry logged = entry("2026-02-15", "5");
        // Healing only ever queries null snapshots, so this entry is untouched.
        when(dailyEntryRepository.findByGoalIdAndTargetValueIsNull(1L)).thenReturn(List.of());

        targetHistoryService.updateTargetHistory(1L, 2L, LocalDate.of(2026, 2, 1),
                null, new BigDecimal("9"), Period.WEEK, false);

        assertEquals(new BigDecimal("5"), logged.getTargetValue());
        verify(dailyEntryRepository, never()).save(any());
    }

    @Test
    void entryStillUncoveredStaysNull() {
        TargetHistory previous = history(1L, "2026-01-01", "2026-01-31");
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of(previous));
        DailyEntry paused = entry("2026-02-15", null);
        when(dailyEntryRepository.findByGoalIdAndTargetValueIsNull(1L)).thenReturn(List.of(paused));

        // New target starts in March; February remains a pause.
        targetHistoryService.addTargetHistory(1L, LocalDate.of(2026, 3, 1),
                null, new BigDecimal("7"), Period.WEEK, false);

        assertNull(paused.getTargetValue());
        verify(dailyEntryRepository, never()).save(any());
    }

    @Test
    void deleteTargetLeavesSnapshotUntouched() {
        TargetHistory february = history(2L, "2026-02-01", "2026-02-28");
        when(targetHistoryRepository.findById(2L)).thenReturn(Optional.of(february));
        DailyEntry logged = entry("2026-02-15", "5");

        targetHistoryService.deleteTargetHistory(1L, 2L);

        assertEquals(new BigDecimal("5"), logged.getTargetValue());
        verify(dailyEntryRepository, never()).findByGoalIdAndTargetValueIsNull(any());
        verify(dailyEntryRepository, never()).save(any());
    }

    @Test
    void addAndUpdateRejectMoreThanTwoDecimalPlaces() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> targetHistoryService.addTargetHistory(1L, LocalDate.of(2026, 2, 1),
                        null, new BigDecimal("0.001"), Period.WEEK, null));
        assertTrue(ex.getMessage().contains("2 decimal places"));
        verify(targetHistoryRepository, never()).save(any());

        TargetHistory h = history(3L, "2026-01-10", null);
        when(targetHistoryRepository.findById(3L)).thenReturn(Optional.of(h));
        assertThrows(IllegalArgumentException.class,
                () -> targetHistoryService.updateTargetHistory(1L, 3L,
                        LocalDate.of(2026, 1, 10), null,
                        new BigDecimal("1.234"), Period.WEEK, null));
        verify(targetHistoryRepository, never()).save(any());

        // Trailing zeros are fine: 1.230 is a 2-decimal value.
        when(targetHistoryRepository.findByGoalIdOrderByValidFromAsc(1L)).thenReturn(List.of());
        TargetHistory result = targetHistoryService.addTargetHistory(1L, LocalDate.of(2026, 2, 1),
                null, new BigDecimal("1.230"), Period.WEEKEND, null);
        assertEquals(new BigDecimal("1.230"), result.getTargetValue());
    }
}
