package io.github.rubenoliveiras.healthmonitor.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * What to monitor and how often. The list of targets lives in configuration
 * (application.yml or environment variables), so the same build can watch any service.
 */
@Validated
@ConfigurationProperties(prefix = "monitor")
public record MonitorProperties(
        @NotNull Duration interval,
        @NotNull Duration defaultTimeout,
        List<@Valid Target> targets) {

    public MonitorProperties {
        targets = targets == null ? List.of() : List.copyOf(targets);
    }

    /**
     * One endpoint to check.
     *
     * @param name           unique, stable identifier; renaming a target creates a new one
     * @param url            full URL to request
     * @param expectedStatus HTTP status that counts as "up" (200 if not set)
     * @param timeout        per-request timeout (falls back to {@code monitor.default-timeout})
     */
    public record Target(
            @NotBlank String name,
            @NotBlank String url,
            @Min(100) @Max(599) Integer expectedStatus,
            Duration timeout) {
    }
}
