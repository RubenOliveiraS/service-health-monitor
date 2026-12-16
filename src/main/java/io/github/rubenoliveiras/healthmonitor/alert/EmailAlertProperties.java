package io.github.rubenoliveiras.healthmonitor.alert;

import java.net.URI;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Email alerts through Brevo's transactional email API. Email is off unless the API
 * key, the sender and at least one recipient are all set.
 *
 * @param apiKey   Brevo API key (secret: give it as an environment variable, never in a file)
 * @param from     sender address, verified in Brevo
 * @param to       recipients; as an environment variable, a comma-separated list
 * @param endpoint Brevo's endpoint; configurable so tests can point it at a local stub
 */
@ConfigurationProperties(prefix = "monitor.alerts.email")
public record EmailAlertProperties(
        String apiKey,
        String from,
        @DefaultValue("Service Health Monitor") String fromName,
        List<String> to,
        @DefaultValue("https://api.brevo.com/v3/smtp/email") URI endpoint) {

    public EmailAlertProperties {
        to = to == null ? List.of() : to.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public boolean enabled() {
        return apiKey != null && !apiKey.isBlank() && from != null && !from.isBlank() && !to.isEmpty();
    }
}
