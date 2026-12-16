package io.github.rubenoliveiras.healthmonitor.incident;

import java.time.Instant;

/**
 * Published when a service is declared down. It carries plain values, not entities,
 * because listeners run after the transaction has finished, when lazy entity
 * fields can no longer be loaded.
 */
public record IncidentOpened(long incidentId, String serviceName, String url, Instant startedAt, String cause) {
}
