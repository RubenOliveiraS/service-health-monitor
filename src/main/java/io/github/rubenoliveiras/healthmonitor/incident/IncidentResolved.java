package io.github.rubenoliveiras.healthmonitor.incident;

import java.time.Duration;
import java.time.Instant;

/** Published when a service that was down answers correctly again. */
public record IncidentResolved(long incidentId, String serviceName, String url,
                               Instant startedAt, Instant resolvedAt, String cause) {

    public Duration downtime() {
        return Duration.between(startedAt, resolvedAt);
    }
}
