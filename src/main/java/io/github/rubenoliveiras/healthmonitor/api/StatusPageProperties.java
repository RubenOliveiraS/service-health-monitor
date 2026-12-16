package io.github.rubenoliveiras.healthmonitor.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** What the public status page shows about itself, for example "OuScouting status". */
@Validated
@ConfigurationProperties(prefix = "monitor.status-page")
public record StatusPageProperties(@DefaultValue("Service status") @NotBlank @Size(max = 80) String title) {
}
