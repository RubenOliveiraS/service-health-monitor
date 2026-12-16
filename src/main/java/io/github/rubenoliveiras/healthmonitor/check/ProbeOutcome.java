package io.github.rubenoliveiras.healthmonitor.check;

/**
 * Result of one HTTP probe, before it is stored.
 *
 * @param httpStatus null when no response arrived
 * @param error      short human-readable reason when the service is not up, else null
 */
public record ProbeOutcome(boolean up, Integer httpStatus, long responseTimeMs, String error) {
}
