package org.techkinglabs.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * Single application time zone. Goaly is a single-user tracker, so "today"
 * means today in the user's zone (Europe/Bratislava by default), not UTC:
 * shortly after local midnight the UTC date is still yesterday and an entry
 * dated today would be rejected as being in the future.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock(@Value("${app.time-zone:Europe/Bratislava}") String timeZone) {
        return Clock.system(ZoneId.of(timeZone));
    }
}
