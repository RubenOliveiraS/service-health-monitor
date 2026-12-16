package io.github.rubenoliveiras.healthmonitor.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Scheduling can be switched off (monitor.scheduling.enabled=false) so integration
 * tests run the checks by hand instead of racing a background timer.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "monitor.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
