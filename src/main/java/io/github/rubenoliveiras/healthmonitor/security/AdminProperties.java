package io.github.rubenoliveiras.healthmonitor.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Credentials for the admin endpoints. Without a password, the admin endpoints are
 * closed to everyone; a short password stops the application from starting.
 */
@Validated
@ConfigurationProperties(prefix = "monitor.admin")
public record AdminProperties(
        @DefaultValue("admin") @NotBlank String username,
        @Size(min = 12, message = "must be at least 12 characters") String password) {

    public boolean configured() {
        return password != null && !password.isBlank();
    }
}
