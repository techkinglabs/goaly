package org.techkinglabs.config;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ClockConfigTest {

    private final ClockConfig clockConfig = new ClockConfig();

    @Test
    void clockUsesConfiguredTimeZone() {
        Clock clock = clockConfig.clock("Europe/Bratislava");

        assertEquals(ZoneId.of("Europe/Bratislava"), clock.getZone());
    }

    @Test
    void bratislavaDateIsAlreadyTomorrowShortlyAfterLocalMidnight() {
        // 23:30 UTC on 1 January is 00:30 on 2 January in Bratislava.
        // With a UTC clock "today" would still be 1 January and an entry
        // dated 2 January would be rejected as being in the future.
        Clock clock = Clock.fixed(
                Instant.parse("2026-01-01T23:30:00Z"),
                clockConfig.clock("Europe/Bratislava").getZone());

        assertEquals(LocalDate.of(2026, 1, 2), LocalDate.now(clock));
    }

    @Test
    void invalidTimeZoneFailsFast() {
        assertThrows(Exception.class, () -> clockConfig.clock("Not/AZone"));
    }
}
