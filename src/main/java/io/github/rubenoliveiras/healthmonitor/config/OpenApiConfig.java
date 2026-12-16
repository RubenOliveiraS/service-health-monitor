package io.github.rubenoliveiras.healthmonitor.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

/** API documentation served at /v3/api-docs (JSON) and /swagger-ui.html (browsable). */
@Configuration
@OpenAPIDefinition(info = @Info(
        title = "service-health-monitor",
        version = "0.3",
        description = "Status, uptime and incidents of the monitored services"))
@SecurityScheme(name = "admin", type = SecuritySchemeType.HTTP, scheme = "basic")
public class OpenApiConfig {
}
