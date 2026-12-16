package io.github.rubenoliveiras.healthmonitor.incident;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * @param failureThreshold consecutive failed checks needed to open an incident. Two is
 *                         the default: a single failed request is often a network blip,
 *                         and alerting on it would make people ignore the alerts.
 */
@Validated
@ConfigurationProperties(prefix = "monitor.incidents")
public record IncidentProperties(@DefaultValue("2") @Min(1) int failureThreshold) {
}
