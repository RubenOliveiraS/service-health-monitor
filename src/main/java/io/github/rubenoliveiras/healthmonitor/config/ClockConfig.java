package io.github.rubenoliveiras.healthmonitor.config;

import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * A single clock bean, so tests can fix "now" instead of depending on the real time.
 *
 * <p>It ticks in microseconds because that is what PostgreSQL stores. With the default
 * nanosecond clock, a timestamp kept in memory would differ from the same timestamp
 * read back from the database (…970107545Z versus …970108Z).
 */
@Configuration
public class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
    }
}
