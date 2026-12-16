package io.github.rubenoliveiras.healthmonitor.domain;

/** Checks and successful checks of one service in a period, computed by the database. */
public record UptimeCount(Long serviceId, Long checks, Long upChecks) {
}
