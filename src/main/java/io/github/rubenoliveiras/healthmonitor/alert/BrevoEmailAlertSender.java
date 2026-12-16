package io.github.rubenoliveiras.healthmonitor.alert;

import io.github.rubenoliveiras.healthmonitor.incident.IncidentOpened;
import io.github.rubenoliveiras.healthmonitor.incident.IncidentResolved;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Sends alerts by email with Brevo's HTTP API (no SMTP server needed).
 *
 * <p>A failure to send is logged and swallowed: an email provider being down must not
 * break the monitoring itself. The log channel still records every incident.
 */
@Component
public class BrevoEmailAlertSender implements AlertSender {

    private static final Logger log = LoggerFactory.getLogger(BrevoEmailAlertSender.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final EmailAlertProperties properties;
    private final RestClient client;

    public BrevoEmailAlertSender(EmailAlertProperties properties) {
        this.properties = properties;
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
        requestFactory.setReadTimeout(TIMEOUT);
        // Buffering sends the JSON with a Content-Length header instead of in chunks,
        // which every HTTP server and proxy accepts.
        this.client = RestClient.builder()
                .requestFactory(new BufferingClientHttpRequestFactory(requestFactory))
                .build();
        if (properties.enabled()) {
            log.info("Email alerts enabled for {} recipient(s)", properties.to().size());
        } else {
            log.info("Email alerts disabled (set monitor.alerts.email.api-key, from and to to enable them)");
        }
    }

    @Override
    public void incidentOpened(IncidentOpened incident) {
        send(AlertText.subject(incident), AlertText.body(incident));
    }

    @Override
    public void incidentResolved(IncidentResolved incident) {
        send(AlertText.subject(incident), AlertText.body(incident));
    }

    private void send(String subject, String text) {
        if (!properties.enabled()) {
            return;
        }
        Map<String, Object> body = Map.of(
                "sender", Map.of("name", properties.fromName(), "email", properties.from()),
                "to", properties.to().stream().map(address -> Map.of("email", address)).toList(),
                "subject", subject,
                "textContent", text);
        try {
            client.post()
                    .uri(properties.endpoint())
                    .header("api-key", properties.apiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            log.info("Alert email sent: {}", subject);
        } catch (RestClientException e) {
            log.error("Could not send alert email '{}': {}", subject, e.getMessage());
        }
    }

    List<String> recipients() {
        return properties.to();
    }
}
