package org.techkinglabs.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.techkinglabs.dto.ActivityMappingRequest;
import org.techkinglabs.dto.ActivityMappingResponse;
import org.techkinglabs.entity.ActivityCoefficient;
import org.techkinglabs.entity.ActivityMapping;
import org.techkinglabs.entity.DailyEntry;
import org.techkinglabs.entity.Goal;
import org.techkinglabs.repository.ActivityCoefficientRepository;
import org.techkinglabs.repository.ActivityMappingRepository;
import org.techkinglabs.repository.DailyEntryRepository;
import org.techkinglabs.repository.GoalRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ActivityMappingServiceTest {

    private static final LocalDate DATE = LocalDate.of(2026, 1, 1);

    @Mock
    private ActivityMappingRepository mappingRepository;
    @Mock
    private ActivityCoefficientRepository coefficientRepository;
    @Mock
    private DailyEntryRepository dailyEntryRepository;
    @Mock
    private GoalRepository goalRepository;
    @Mock
    private TargetHistoryService targetHistoryService;

    @InjectMocks
    private ActivityMappingService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(goal(1L, "Ice Skating", "kcal")));
        when(goalRepository.findById(2L)).thenReturn(Optional.of(goal(2L, "Physical Activity", "steps")));
        when(targetHistoryService.getEffectiveTarget(eq(2L), any())).thenReturn(new BigDecimal("49000"));
        when(dailyEntryRepository.save(any(DailyEntry.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private Goal goal(Long id, String name, String unit) {
        Goal goal = new Goal();
        goal.setId(id);
        goal.setName(name);
        goal.setUnit(unit);
        return goal;
    }

    private ActivityMapping mapping(boolean enabled) {
        ActivityMapping mapping = new ActivityMapping();
        mapping.setId(10L);
        mapping.setSourceGoalId(1L);
        mapping.setTargetGoalId(2L);
        mapping.setEnabled(enabled);
        return mapping;
    }

    private ActivityCoefficient coefficient(String value, LocalDate validFrom) {
        ActivityCoefficient coefficient = new ActivityCoefficient();
        coefficient.setMappingId(10L);
        coefficient.setCoefficient(new BigDecimal(value));
        coefficient.setValidFrom(validFrom);
        return coefficient;
    }

    private DailyEntry sourceEntry() {
        DailyEntry entry = new DailyEntry();
        entry.setId(5L);
        entry.setGoalId(1L);
        entry.setEntryDate(DATE);
        entry.setActualValue(new BigDecimal("300"));
        entry.setNote("30 min");
        return entry;
    }

    private void stubCoefficient(String value) {
        when(coefficientRepository.findFirstByMappingIdAndValidFromLessThanEqualOrderByValidFromDesc(eq(10L), any()))
                .thenReturn(Optional.of(coefficient(value, DATE.minusMonths(1))));
    }

    // --------------------------------------------------------------
    // Projection on entry create / update / delete
    // --------------------------------------------------------------

    @Test
    void createProjectsSourceEntryIntoTargetGoal() {
        when(mappingRepository.findBySourceGoalId(1L)).thenReturn(Optional.of(mapping(true)));
        stubCoefficient("20");

        DailyEntry source = sourceEntry();
        service.onEntryCreated(source, null);

        // No explicit choice under an enabled mapping: counting is the
        // default and is persisted as such.
        assertEquals(Boolean.TRUE, source.getCountTowardTarget());

        ArgumentCaptor<DailyEntry> captor = ArgumentCaptor.forClass(DailyEntry.class);
        verify(dailyEntryRepository).save(captor.capture());
        DailyEntry generated = captor.getValue();
        assertNull(generated.getCountTowardTarget());
        assertEquals(2L, generated.getGoalId());
        assertEquals(DATE, generated.getEntryDate());
        assertEquals(0, new BigDecimal("6000").compareTo(generated.getActualValue()));
        assertEquals(new BigDecimal("49000"), generated.getTargetValue());
        assertEquals(5L, generated.getSourceEntryId());
        assertEquals(10L, generated.getActivityMappingId());
        assertTrue(generated.isGenerated());
        assertEquals("Calculated from Ice Skating (300 kcal) · 30 min", generated.getNote());
    }

    @Test
    void projectionRoundsToTwoDecimalsHalfUp() {
        when(mappingRepository.findBySourceGoalId(1L)).thenReturn(Optional.of(mapping(true)));
        // 300 * 20.000017 = 6000.0051 -> 6000.01 at scale 2, HALF_UP.
        stubCoefficient("20.000017");

        service.onEntryCreated(sourceEntry(), null);

        ArgumentCaptor<DailyEntry> captor = ArgumentCaptor.forClass(DailyEntry.class);
        verify(dailyEntryRepository).save(captor.capture());
        assertEquals(new BigDecimal("6000.01"), captor.getValue().getActualValue());
    }

    @Test
    void createOptOutAndDisabledMappingDoNotProject() {
        when(mappingRepository.findBySourceGoalId(1L)).thenReturn(Optional.of(mapping(true)));
        DailyEntry optedOut = sourceEntry();
        service.onEntryCreated(optedOut, false);
        // The opt-out is persisted, not just implied by the missing
        // generated entry.
        assertEquals(Boolean.FALSE, optedOut.getCountTowardTarget());
        verify(dailyEntryRepository, never()).save(any());

        when(mappingRepository.findBySourceGoalId(1L)).thenReturn(Optional.of(mapping(false)));
        DailyEntry explicitOptIn = sourceEntry();
        service.onEntryCreated(explicitOptIn, true);
        assertEquals(Boolean.TRUE, explicitOptIn.getCountTowardTarget());
        verify(dailyEntryRepository, never()).save(any());

        // No explicit choice while the mapping is disabled: no choice
        // is recorded either.
        DailyEntry noChoice = sourceEntry();
        service.onEntryCreated(noChoice, null);
        assertNull(noChoice.getCountTowardTarget());
        verify(dailyEntryRepository, never()).save(any());
    }

    @Test
    void createWithoutMappingStoresExplicitChoiceAsGiven() {
        when(mappingRepository.findBySourceGoalId(1L)).thenReturn(Optional.empty());

        DailyEntry optedOut = sourceEntry();
        service.onEntryCreated(optedOut, false);
        assertEquals(Boolean.FALSE, optedOut.getCountTowardTarget());

        DailyEntry noChoice = sourceEntry();
        service.onEntryCreated(noChoice, null);
        assertNull(noChoice.getCountTowardTarget());

        verify(dailyEntryRepository, never()).save(any());
    }

    @Test
    void updateSyncsExistingGeneratedEntry() {
        DailyEntry source = sourceEntry();
        source.setActualValue(new BigDecimal("350"));
        source.setNote("35 min");
        DailyEntry generated = new DailyEntry();
        generated.setId(6L);
        generated.setGoalId(2L);
        generated.setSourceEntryId(5L);
        generated.setActivityMappingId(10L);
        generated.setCountTowardTarget(Boolean.TRUE);

        when(dailyEntryRepository.findBySourceEntryId(5L)).thenReturn(Optional.of(generated));
        when(mappingRepository.findBySourceGoalId(1L)).thenReturn(Optional.of(mapping(true)));
        stubCoefficient("20");

        // Null countTowardTarget keeps the stored choice (here: none
        // recorded, a pre-mapping entry) and keeps syncing an existing
        // projection.
        service.onEntryUpdated(source, null);

        assertNull(source.getCountTowardTarget());
        assertNull(generated.getCountTowardTarget());
        assertEquals(0, new BigDecimal("7000").compareTo(generated.getActualValue()));
        assertEquals("Calculated from Ice Skating (350 kcal) · 35 min", generated.getNote());
        verify(dailyEntryRepository).save(generated);
    }

    @Test
    void updateOptOutDeletesAndOptInCreatesGeneratedEntry() {
        DailyEntry source = sourceEntry();
        DailyEntry generated = new DailyEntry();
        generated.setId(6L);
        generated.setSourceEntryId(5L);

        when(dailyEntryRepository.findBySourceEntryId(5L)).thenReturn(Optional.of(generated));
        service.onEntryUpdated(source, false);
        verify(dailyEntryRepository).delete(generated);
        assertEquals(Boolean.FALSE, source.getCountTowardTarget());

        // No generated entry + null choice: the persisted opt-out
        // stands, the projection is not recreated.
        when(dailyEntryRepository.findBySourceEntryId(5L)).thenReturn(Optional.empty());
        when(mappingRepository.findBySourceGoalId(1L)).thenReturn(Optional.of(mapping(true)));
        service.onEntryUpdated(source, null);
        assertEquals(Boolean.FALSE, source.getCountTowardTarget());
        verify(dailyEntryRepository, never()).save(any());

        // Explicit opt-in creates it and persists the new choice.
        stubCoefficient("20");
        service.onEntryUpdated(source, true);
        assertEquals(Boolean.TRUE, source.getCountTowardTarget());
        verify(dailyEntryRepository).save(any(DailyEntry.class));
    }

    @Test
    void updateWithStoredOptInCreatesMissingGeneratedEntry() {
        // Entry opted in while the mapping was disabled (or its
        // projection was removed with an earlier mapping): a later
        // update without an explicit choice creates the projection
        // once an enabled mapping exists.
        DailyEntry source = sourceEntry();
        source.setCountTowardTarget(Boolean.TRUE);
        when(dailyEntryRepository.findBySourceEntryId(5L)).thenReturn(Optional.empty());
        when(mappingRepository.findBySourceGoalId(1L)).thenReturn(Optional.of(mapping(true)));
        stubCoefficient("20");

        service.onEntryUpdated(source, null);

        verify(dailyEntryRepository).save(any(DailyEntry.class));
    }

    @Test
    void updateWithStoredOptOutDeletesStaleGeneratedEntry() {
        DailyEntry source = sourceEntry();
        source.setCountTowardTarget(Boolean.FALSE);
        DailyEntry generated = new DailyEntry();
        generated.setId(6L);
        generated.setSourceEntryId(5L);
        when(dailyEntryRepository.findBySourceEntryId(5L)).thenReturn(Optional.of(generated));

        service.onEntryUpdated(source, null);

        verify(dailyEntryRepository).delete(generated);
        verify(dailyEntryRepository, never()).save(any());
    }

    @Test
    void deleteSourceDeletesGeneratedEntry() {
        DailyEntry generated = new DailyEntry();
        generated.setId(6L);
        generated.setSourceEntryId(5L);
        when(dailyEntryRepository.findBySourceEntryId(5L)).thenReturn(Optional.of(generated));

        service.onEntryDeleted(sourceEntry());

        verify(dailyEntryRepository).delete(generated);
    }

    @Test
    void coefficientEffectiveFallsBackToEarliestRow() {
        when(coefficientRepository.findFirstByMappingIdAndValidFromLessThanEqualOrderByValidFromDesc(10L, DATE))
                .thenReturn(Optional.empty());
        when(coefficientRepository.findFirstByMappingIdOrderByValidFromAsc(10L))
                .thenReturn(Optional.of(coefficient("15", DATE.plusMonths(1))));

        assertEquals(new BigDecimal("15"), service.coefficientEffectiveOn(10L, DATE));
    }

    // --------------------------------------------------------------
    // Mapping validation
    // --------------------------------------------------------------

    private ActivityMappingRequest request(Long source, Long target) {
        return new ActivityMappingRequest(source, target,
                new BigDecimal("20"), DATE, true, true, "20 steps per kcal");
    }

    @Test
    void mappingRejectsSameSourceAndTarget() {
        assertThrows(IllegalArgumentException.class, () -> service.createMapping(request(1L, 1L)));
    }

    @Test
    void mappingRejectsSecondTargetForSameSource() {
        when(mappingRepository.findBySourceGoalId(1L)).thenReturn(Optional.of(mapping(true)));
        assertThrows(IllegalArgumentException.class, () -> service.createMapping(request(1L, 2L)));
    }

    @Test
    void mappingRejectsChainingBothWays() {
        // Target already counts toward another goal.
        when(mappingRepository.findBySourceGoalId(1L)).thenReturn(Optional.empty());
        when(mappingRepository.findBySourceGoalId(2L)).thenReturn(Optional.of(mapping(true)));
        assertThrows(IllegalArgumentException.class, () -> service.createMapping(request(1L, 2L)));

        // Source is already an aggregate target.
        when(mappingRepository.findBySourceGoalId(2L)).thenReturn(Optional.empty());
        when(mappingRepository.findByTargetGoalId(1L)).thenReturn(Optional.of(mapping(true)));
        assertThrows(IllegalArgumentException.class, () -> service.createMapping(request(1L, 2L)));
    }

    // --------------------------------------------------------------
    // Backfill, coefficient history, regeneration, deletion
    // --------------------------------------------------------------

    @Test
    void createMappingBackfillsAllNonOptedOutEntries() {
        DailyEntry first = sourceEntry();
        DailyEntry second = sourceEntry();
        second.setId(7L);
        // Opted out before the mapping existed: backfill must not
        // resurrect it.
        DailyEntry optedOut = sourceEntry();
        optedOut.setId(8L);
        optedOut.setCountTowardTarget(Boolean.FALSE);

        when(mappingRepository.findBySourceGoalId(1L)).thenReturn(Optional.empty());
        when(mappingRepository.findBySourceGoalId(2L)).thenReturn(Optional.empty());
        when(mappingRepository.findByTargetGoalId(1L)).thenReturn(Optional.empty());
        when(mappingRepository.save(any(ActivityMapping.class))).thenAnswer(inv -> {
            ActivityMapping m = inv.getArgument(0);
            m.setId(10L);
            return m;
        });
        when(coefficientRepository.findByMappingIdAndValidFrom(10L, DATE)).thenReturn(Optional.empty());
        when(dailyEntryRepository.findByGoalIdAndSourceEntryIdIsNull(1L))
                .thenReturn(List.of(first, second, optedOut));
        when(dailyEntryRepository.findBySourceEntryId(any())).thenReturn(Optional.empty());
        stubCoefficient("20");
        when(dailyEntryRepository.countByActivityMappingId(10L)).thenReturn(2L);
        when(coefficientRepository.findFirstByMappingIdOrderByValidFromDesc(10L))
                .thenReturn(Optional.of(coefficient("20", DATE)));

        ActivityMappingResponse response = service.createMapping(request(1L, 2L));

        assertEquals(2L, response.generatedCount());
        assertEquals(new BigDecimal("20"), response.coefficient());
        assertEquals("20 steps per kcal", response.description());
        verify(dailyEntryRepository, times(2)).save(any(DailyEntry.class));
    }

    @Test
    void coefficientChangeAddsHistoryRowAndRecalculates() {
        ActivityMapping mapping = mapping(true);
        DailyEntry source = sourceEntry();
        DailyEntry generated = new DailyEntry();
        generated.setId(6L);
        generated.setGoalId(2L);
        generated.setSourceEntryId(5L);
        generated.setActivityMappingId(10L);
        generated.setActualValue(new BigDecimal("6000"));

        when(mappingRepository.findById(10L)).thenReturn(Optional.of(mapping));
        when(mappingRepository.findBySourceGoalIdAndIdNot(1L, 10L)).thenReturn(Optional.empty());
        when(mappingRepository.findBySourceGoalIdAndIdNot(2L, 10L)).thenReturn(Optional.empty());
        when(mappingRepository.findByTargetGoalIdAndIdNot(1L, 10L)).thenReturn(Optional.empty());
        when(mappingRepository.save(any(ActivityMapping.class))).thenAnswer(inv -> inv.getArgument(0));
        LocalDate newValidFrom = DATE.plusMonths(1);
        when(coefficientRepository.findByMappingIdAndValidFrom(10L, newValidFrom)).thenReturn(Optional.empty());
        when(dailyEntryRepository.findByActivityMappingId(10L)).thenReturn(List.of(generated));
        when(dailyEntryRepository.findById(5L)).thenReturn(Optional.of(source));
        stubCoefficient("25");
        when(dailyEntryRepository.countByActivityMappingId(10L)).thenReturn(1L);
        when(coefficientRepository.findFirstByMappingIdOrderByValidFromDesc(10L))
                .thenReturn(Optional.of(coefficient("25", newValidFrom)));

        ActivityMappingResponse response = service.updateMapping(10L, new ActivityMappingRequest(
                1L, 2L, new BigDecimal("25"), newValidFrom, true, false, null));

        // New history row saved, generated entry recalculated 300 * 25.
        ArgumentCaptor<ActivityCoefficient> captor = ArgumentCaptor.forClass(ActivityCoefficient.class);
        verify(coefficientRepository).save(captor.capture());
        assertEquals(new BigDecimal("25"), captor.getValue().getCoefficient());
        assertEquals(newValidFrom, captor.getValue().getValidFrom());
        assertEquals(0, new BigDecimal("7500").compareTo(generated.getActualValue()));
        assertEquals(new BigDecimal("25"), response.coefficient());
    }

    @Test
    void sameValidFromReplacesCoefficientRow() {
        ActivityMapping mapping = mapping(true);
        ActivityCoefficient existing = coefficient("20", DATE);

        when(mappingRepository.findById(10L)).thenReturn(Optional.of(mapping));
        when(mappingRepository.findBySourceGoalIdAndIdNot(1L, 10L)).thenReturn(Optional.empty());
        when(mappingRepository.findBySourceGoalIdAndIdNot(2L, 10L)).thenReturn(Optional.empty());
        when(mappingRepository.findByTargetGoalIdAndIdNot(1L, 10L)).thenReturn(Optional.empty());
        when(mappingRepository.save(any(ActivityMapping.class))).thenAnswer(inv -> inv.getArgument(0));
        when(coefficientRepository.findByMappingIdAndValidFrom(10L, DATE)).thenReturn(Optional.of(existing));
        when(dailyEntryRepository.findByActivityMappingId(10L)).thenReturn(List.of());
        when(coefficientRepository.findFirstByMappingIdOrderByValidFromDesc(10L))
                .thenReturn(Optional.of(existing));

        service.updateMapping(10L, new ActivityMappingRequest(
                1L, 2L, new BigDecimal("22"), DATE, true, false, null));

        assertEquals(new BigDecimal("22"), existing.getCoefficient());
        verify(coefficientRepository).save(existing);
    }

    @Test
    void regenerateDeletesGeneratedOfOptedOutSource() {
        ActivityMapping mapping = mapping(true);
        DailyEntry source = sourceEntry();
        source.setCountTowardTarget(Boolean.FALSE);
        DailyEntry generated = new DailyEntry();
        generated.setId(6L);
        generated.setSourceEntryId(5L);
        generated.setActivityMappingId(10L);

        when(mappingRepository.findById(10L)).thenReturn(Optional.of(mapping));
        when(mappingRepository.findBySourceGoalIdAndIdNot(1L, 10L)).thenReturn(Optional.empty());
        when(mappingRepository.findBySourceGoalIdAndIdNot(2L, 10L)).thenReturn(Optional.empty());
        when(mappingRepository.findByTargetGoalIdAndIdNot(1L, 10L)).thenReturn(Optional.empty());
        when(mappingRepository.save(any(ActivityMapping.class))).thenAnswer(inv -> inv.getArgument(0));
        when(coefficientRepository.findByMappingIdAndValidFrom(10L, DATE)).thenReturn(Optional.empty());
        when(dailyEntryRepository.findByActivityMappingId(10L)).thenReturn(List.of(generated));
        when(dailyEntryRepository.findById(5L)).thenReturn(Optional.of(source));
        when(coefficientRepository.findFirstByMappingIdOrderByValidFromDesc(10L))
                .thenReturn(Optional.of(coefficient("20", DATE)));

        ActivityMappingResponse response = service.updateMapping(10L, new ActivityMappingRequest(
                1L, 2L, new BigDecimal("20"), DATE, true, false, null));

        verify(dailyEntryRepository).delete(generated);
    }

    @Test
    void reEnablingMappingBackfillsButNotOptedOutEntries() {
        ActivityMapping mapping = mapping(false);
        DailyEntry normal = sourceEntry();
        DailyEntry optedOut = sourceEntry();
        optedOut.setId(7L);
        optedOut.setCountTowardTarget(Boolean.FALSE);

        when(mappingRepository.findById(10L)).thenReturn(Optional.of(mapping));
        when(mappingRepository.findBySourceGoalIdAndIdNot(1L, 10L)).thenReturn(Optional.empty());
        when(mappingRepository.findBySourceGoalIdAndIdNot(2L, 10L)).thenReturn(Optional.empty());
        when(mappingRepository.findByTargetGoalIdAndIdNot(1L, 10L)).thenReturn(Optional.empty());
        when(mappingRepository.save(any(ActivityMapping.class))).thenAnswer(inv -> inv.getArgument(0));
        when(coefficientRepository.findByMappingIdAndValidFrom(10L, DATE)).thenReturn(Optional.empty());
        when(dailyEntryRepository.findByActivityMappingId(10L)).thenReturn(List.of());
        when(dailyEntryRepository.findByGoalIdAndSourceEntryIdIsNull(1L))
                .thenReturn(List.of(normal, optedOut));
        when(dailyEntryRepository.findBySourceEntryId(any())).thenReturn(Optional.empty());
        stubCoefficient("20");
        when(dailyEntryRepository.countByActivityMappingId(10L)).thenReturn(1L);
        when(coefficientRepository.findFirstByMappingIdOrderByValidFromDesc(10L))
                .thenReturn(Optional.of(coefficient("20", DATE)));

        ActivityMappingResponse response = service.updateMapping(10L, new ActivityMappingRequest(
                1L, 2L, new BigDecimal("20"), DATE, true, true, "20 steps per kcal"));

        assertTrue(response.enabled());
        assertEquals(1L, response.generatedCount());
        verify(dailyEntryRepository, times(1)).save(any(DailyEntry.class));
    }

    @Test
    void deleteMappingDeletesGeneratedEntriesAndCoefficients() {
        ActivityMapping mapping = mapping(true);
        when(mappingRepository.findById(10L)).thenReturn(Optional.of(mapping));

        service.deleteMapping(10L);

        verify(dailyEntryRepository).deleteByActivityMappingId(10L);
        verify(coefficientRepository).deleteByMappingId(10L);
        verify(mappingRepository).delete(mapping);
    }

    @Test
    void deleteMappingsForGoalCleansBothDirections() {
        ActivityMapping mapping = mapping(true);
        when(mappingRepository.findBySourceGoalIdOrTargetGoalId(2L, 2L)).thenReturn(List.of(mapping));

        service.deleteMappingsForGoal(2L);

        verify(dailyEntryRepository).deleteByActivityMappingId(10L);
        verify(coefficientRepository).deleteByMappingId(10L);
        verify(mappingRepository).delete(mapping);
    }

    @Test
    void updateSyncPreservesGeneratedSnapshotUnlessDateChanges() {
        DailyEntry source = sourceEntry();
        source.setActualValue(new BigDecimal("350"));
        DailyEntry generated = new DailyEntry();
        generated.setId(6L);
        generated.setGoalId(2L);
        generated.setEntryDate(DATE);
        generated.setSourceEntryId(5L);
        generated.setActivityMappingId(10L);
        // Snapshot from when the projection was first created; the
        // effective target has since changed (stub returns 49000).
        generated.setTargetValue(new BigDecimal("40000"));

        when(dailyEntryRepository.findBySourceEntryId(5L)).thenReturn(Optional.of(generated));
        when(mappingRepository.findBySourceGoalId(1L)).thenReturn(Optional.of(mapping(true)));
        stubCoefficient("20");

        // Value-only sync on the same date preserves the snapshot.
        service.onEntryUpdated(source, null);
        assertEquals(new BigDecimal("40000"), generated.getTargetValue());
        assertEquals(0, new BigDecimal("7000").compareTo(generated.getActualValue()));

        // Moving the source to another date recalculates it.
        source.setEntryDate(DATE.plusDays(1));
        service.onEntryUpdated(source, null);
        assertEquals(DATE.plusDays(1), generated.getEntryDate());
        assertEquals(new BigDecimal("49000"), generated.getTargetValue());
    }
}
