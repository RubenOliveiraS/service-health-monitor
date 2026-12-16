package io.github.rubenoliveiras.healthmonitor.check;

import io.github.rubenoliveiras.healthmonitor.config.MonitorProperties;
import io.github.rubenoliveiras.healthmonitor.config.MonitorProperties.Target;
import io.github.rubenoliveiras.healthmonitor.domain.MonitoredService;
import io.github.rubenoliveiras.healthmonitor.domain.MonitoredServiceRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Makes the monitored_service table match the configured targets at startup:
 * new targets are inserted, changed ones updated, and missing ones disabled.
 */
@Component
public class TargetSynchronizer {

    private static final Logger log = LoggerFactory.getLogger(TargetSynchronizer.class);
    private static final int DEFAULT_EXPECTED_STATUS = 200;

    private final MonitorProperties properties;
    private final MonitoredServiceRepository services;
    private final Clock clock;

    public TargetSynchronizer(MonitorProperties properties, MonitoredServiceRepository services, Clock clock) {
        this.properties = properties;
        this.services = services;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void synchronize() {
        Set<String> configured = new HashSet<>();
        for (Target target : properties.targets()) {
            if (!configured.add(target.name())) {
                throw new IllegalStateException("Duplicate monitor target name: " + target.name());
            }
            int expected = target.expectedStatus() != null ? target.expectedStatus() : DEFAULT_EXPECTED_STATUS;
            Duration timeout = target.timeout() != null ? target.timeout() : properties.defaultTimeout();

            services.findByName(target.name()).ifPresentOrElse(
                    existing -> {
                        if (existing.update(target.url(), expected, timeout)) {
                            log.info("Updated target {}", target.name());
                        }
                    },
                    () -> {
                        services.save(new MonitoredService(target.name(), target.url(), expected, timeout,
                                clock.instant()));
                        log.info("Added target {}", target.name());
                    });
        }

        for (MonitoredService service : services.findByEnabledTrueOrderByNameAsc()) {
            if (!configured.contains(service.getName())) {
                service.disable();
                log.info("Disabled target {} (no longer in configuration)", service.getName());
            }
        }
    }
}
