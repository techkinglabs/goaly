package org.techkinglabs.mapper;

import org.junit.jupiter.api.Test;
import org.techkinglabs.dto.GoalCreateRequest;
import org.techkinglabs.dto.GoalRequest;
import org.techkinglabs.entity.Goal;
import org.techkinglabs.entity.TargetHistory;
import org.techkinglabs.model.GoalPriority;
import org.techkinglabs.model.Period;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoalMapperTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 2, 15);

    private Goal goal(boolean manualActive) {
        Goal g = new Goal();
        g.setId(1L);
        g.setName("Steps");
        g.setUnit("steps");
        g.setActive(manualActive);
        return g;
    }

    private TargetHistory history(String from, String to) {
        TargetHistory h = new TargetHistory();
        h.setGoalId(1L);
        h.setValidFrom(LocalDate.parse(from));
        h.setValidTo(to == null ? null : LocalDate.parse(to));
        h.setTargetValue(new BigDecimal("7000"));
        h.setPeriod(Period.WEEK);
        return h;
    }

    @Test
    void coveringTargetIsActive() {
        assertTrue(GoalMapper.toResponse(goal(true),
                List.of(history("2026-02-01", null)), TODAY).active());
    }

    @Test
    void expiredTargetIsInactive() {
        assertFalse(GoalMapper.toResponse(goal(true),
                List.of(history("2026-01-01", "2026-01-31")), TODAY).active());
    }

    @Test
    void pausedGoalKeepsManualActiveTrue() {
        // Derived active is false during a pause, but the stored manual
        // flag must survive so editing the goal does not archive it.
        var response = GoalMapper.toResponse(goal(true),
                List.of(history("2026-01-01", "2026-01-31")), TODAY);
        assertFalse(response.active());
        assertTrue(response.manualActive());
    }

    @Test
    void pauseGapAndFutureTargetAreInactive() {
        assertFalse(GoalMapper.toResponse(goal(true),
                List.of(history("2026-01-01", "2026-01-31"),
                        history("2026-03-01", null)), TODAY).active());
    }

    @Test
    void manualInactiveStaysInactive() {
        var response = GoalMapper.toResponse(goal(false),
                List.of(history("2026-02-01", null)), TODAY);
        assertFalse(response.active());
        assertFalse(response.manualActive());
    }

    @Test
    void newGoalDefaultsToMediumPriority() {
        assertEquals(GoalPriority.MEDIUM, new Goal().getPriority());
    }

    @Test
    void createWithoutPriorityDefaultsToMedium() {
        Goal created = GoalMapper.toEntity(new GoalCreateRequest(
                "Run", "km", null, null, new BigDecimal("5"), Period.WEEK, null, null));
        assertEquals(GoalPriority.MEDIUM, created.getPriority());
    }

    @Test
    void createWithExplicitPriorityKeepsIt() {
        Goal created = GoalMapper.toEntity(new GoalCreateRequest(
                "Run", "km", null, null, new BigDecimal("5"), Period.WEEK, null,
                GoalPriority.HIGH));
        assertEquals(GoalPriority.HIGH, created.getPriority());
    }

    @Test
    void updateWithoutPriorityPreservesStoredPriority() {
        // An old client that sends no priority must not reset HIGH.
        Goal existing = goal(true);
        existing.setPriority(GoalPriority.HIGH);
        GoalMapper.updateEntityFromRequest(
                new GoalRequest("Steps daily", "steps", true, null, null, null), existing);
        assertEquals(GoalPriority.HIGH, existing.getPriority());
        assertEquals("Steps daily", existing.getName());
    }

    @Test
    void updateWithExplicitPriorityReplacesIt() {
        Goal existing = goal(true);
        existing.setPriority(GoalPriority.HIGH);
        GoalMapper.updateEntityFromRequest(
                new GoalRequest("Steps", "steps", true, null, null, GoalPriority.LOW), existing);
        assertEquals(GoalPriority.LOW, existing.getPriority());
    }

    @Test
    void responseCarriesPriority() {
        Goal g = goal(true);
        g.setPriority(GoalPriority.LOW);
        assertEquals(GoalPriority.LOW,
                GoalMapper.toResponse(g, List.of(), TODAY).priority());
    }

    @Test
    void noHistoryIsInactive() {
        assertFalse(GoalMapper.toResponse(goal(true), List.of(), TODAY).active());
        assertFalse(GoalMapper.toResponse(goal(true), null, TODAY).active());
    }
}
