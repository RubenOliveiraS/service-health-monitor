package io.github.rubenoliveiras.healthmonitor.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.github.rubenoliveiras.healthmonitor.incident.IncidentOpened;
import io.github.rubenoliveiras.healthmonitor.incident.IncidentResolved;
import io.github.rubenoliveiras.healthmonitor.support.StubServer;
import io.github.rubenoliveiras.healthmonitor.support.StubServer.RecordedRequest;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BrevoEmailAlertSenderTest {

    private static StubServer brevo;
    private static final Instant START = Instant.parse("2026-12-16T10:00:00Z");
    private static final IncidentOpened OPENED =
            new IncidentOpened(1, "api", "https://api.example.com/health", START, "Connection refused");

    @BeforeAll
    static void start() {
        brevo = StubServer.start().respond("/v3/smtp/email", 201).respond("/broken", 500);
    }

    @AfterAll
    static void stop() {
        brevo.close();
    }

    @BeforeEach
    void clear() {
        brevo.clearRequests();
    }

    private static EmailAlertProperties properties(String path, String apiKey, List<String> to) {
        return new EmailAlertProperties(apiKey, "monitor@example.com", "Monitor", to, URI.create(brevo.url(path)));
    }

    @Test
    void sendsTheIncidentToBrevoWithTheApiKey() {
        var sender = new BrevoEmailAlertSender(
                properties("/v3/smtp/email", "test-key", List.of("ops@example.com", " dev@example.com ")));

        sender.incidentOpened(OPENED);

        RecordedRequest request = brevo.requests().getFirst();
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.headers()).containsEntry("api-key", "test-key");
        assertThat(request.headers().get("content-type")).startsWith("application/json");
        assertThat(request.body())
                .contains("\"subject\":\"[DOWN] api\"")
                .contains("\"email\":\"monitor@example.com\"")
                .contains("\"email\":\"ops@example.com\"")
                .contains("\"email\":\"dev@example.com\"")
                .contains("Connection refused");
    }

    @Test
    void recoveryEmailSaysForHowLongTheServiceWasDown() {
        var sender = new BrevoEmailAlertSender(properties("/v3/smtp/email", "test-key", List.of("ops@example.com")));

        sender.incidentResolved(new IncidentResolved(1, "api", "https://api.example.com/health", START,
                START.plusSeconds(754), "Connection refused"));

        assertThat(brevo.requests().getFirst().body()).contains("\"subject\":\"[RECOVERED] api after 12 min\"");
    }

    @Test
    void sendsNothingWhenNotConfigured() {
        new BrevoEmailAlertSender(properties("/v3/smtp/email", null, List.of("ops@example.com")))
                .incidentOpened(OPENED);
        new BrevoEmailAlertSender(properties("/v3/smtp/email", "test-key", List.of()))
                .incidentOpened(OPENED);

        assertThat(brevo.requests()).isEmpty();
    }

    @Test
    void providerErrorIsLoggedNotThrown() {
        var sender = new BrevoEmailAlertSender(properties("/broken", "test-key", List.of("ops@example.com")));

        assertThatCode(() -> sender.incidentOpened(OPENED)).doesNotThrowAnyException();
        assertThat(brevo.requests()).hasSize(1);
    }
}
