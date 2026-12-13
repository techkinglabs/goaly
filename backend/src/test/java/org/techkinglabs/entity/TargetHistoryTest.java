package org.techkinglabs.entity;

import org.junit.jupiter.api.Test;
import org.techkinglabs.model.Period;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TargetHistoryTest {

    private TargetHistory history(Long id, String from, String to, String value) {
        TargetHistory h = new TargetHistory();
        h.setId(id);
        h.setGoalId(1L);
        h.setValidFrom(LocalDate.parse(from));
        h.setValidTo(to == null ? null : LocalDate.parse(to));
        h.setTargetValue(new BigDecimal(value));
        h.setPeriod(Period.WEEK);
        return h;
    }

    @Test
    void effectiveOnPicksLatestCoveringRecord() {
        TargetHistory older = history(1L, "2026-01-01", "2026-03-31", "5");
        TargetHistory newer = history(2L, "2026-02-01", null, "7");

        assertEquals(newer, TargetHistory.effectiveOn(
                List.of(older, newer), LocalDate.of(2026, 2, 15)).orElseThrow());
        assertEquals(older, TargetHistory.effectiveOn(
                List.of(older, newer), LocalDate.of(2026, 1, 15)).orElseThrow());
    }

    @Test
    void effectiveOnIsEmptyInPauseGapAndOutsideRange() {
        TargetHistory ended = history(1L, "2026-01-01", "2026-01-31", "5");
        TargetHistory resumed = history(2L, "2026-03-01", null, "7");
        List<TargetHistory> histories = List.of(ended, resumed);

        assertTrue(TargetHistory.effectiveOn(histories, LocalDate.of(2026, 2, 15)).isEmpty());
        assertTrue(TargetHistory.effectiveOn(histories, LocalDate.of(2025, 12, 15)).isEmpty());
        assertTrue(TargetHistory.effectiveOn(null, LocalDate.of(2026, 1, 15)).isEmpty());
        assertTrue(TargetHistory.effectiveOn(histories, null).isEmpty());
    }

    @Test
    void coversIncludesBothBoundaryDays() {
        TargetHistory h = history(1L, "2026-01-01", "2026-01-31", "5");

        assertTrue(h.covers(LocalDate.of(2026, 1, 1)));
        assertTrue(h.covers(LocalDate.of(2026, 1, 31)));
    }
}
