package io.github.rubenoliveiras.healthmonitor.check;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rubenoliveiras.healthmonitor.support.StubServer;
import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class HttpHealthProbeTest {

    private static StubServer server;
    private final HttpHealthProbe probe = new HttpHealthProbe();

    @BeforeAll
    static void startServer() {
        server = StubServer.start()
                .respond("/ok", 200)
                .respond("/error", 503)
                .respond("/created", 201)
                .respond("/redirect", 302)
                .respond("/slow", 200, Duration.ofSeconds(2));
    }

    @AfterAll
    static void stopServer() {
        server.close();
    }

    @Test
    void expectedStatusMeansUp() {
        ProbeOutcome outcome = probe.probe(server.url("/ok"), 200, Duration.ofSeconds(5));

        assertThat(outcome.up()).isTrue();
        assertThat(outcome.httpStatus()).isEqualTo(200);
        assertThat(outcome.error()).isNull();
        assertThat(outcome.responseTimeMs()).isNotNegative();
    }

    @Test
    void serverErrorMeansDownAndKeepsTheStatus() {
        ProbeOutcome outcome = probe.probe(server.url("/error"), 200, Duration.ofSeconds(5));

        assertThat(outcome.up()).isFalse();
        assertThat(outcome.httpStatus()).isEqualTo(503);
        assertThat(outcome.error()).isEqualTo("Expected HTTP 200 but got 503");
    }

    @Test
    void anyOtherSuccessCodeIsNotEnoughWhenAnExactCodeIsExpected() {
        assertThat(probe.probe(server.url("/created"), 200, Duration.ofSeconds(5)).up()).isFalse();
        assertThat(probe.probe(server.url("/created"), 201, Duration.ofSeconds(5)).up()).isTrue();
    }

    @Test
    void redirectsAreNotFollowed() {
        ProbeOutcome outcome = probe.probe(server.url("/redirect"), 200, Duration.ofSeconds(5));

        assertThat(outcome.up()).isFalse();
        assertThat(outcome.httpStatus()).isEqualTo(302);
    }

    @Test
    void slowResponseTimesOut() {
        ProbeOutcome outcome = probe.probe(server.url("/slow"), 200, Duration.ofMillis(300));

        assertThat(outcome.up()).isFalse();
        assertThat(outcome.httpStatus()).isNull();
        assertThat(outcome.error()).isEqualTo("No response within 300 ms");
    }

    @Test
    void closedPortIsReportedAsConnectionRefused() throws IOException {
        int freePort;
        try (ServerSocket socket = new ServerSocket(0)) {
            freePort = socket.getLocalPort();
        }

        ProbeOutcome outcome = probe.probe("http://127.0.0.1:" + freePort + "/health", 200, Duration.ofSeconds(2));

        assertThat(outcome.up()).isFalse();
        assertThat(outcome.httpStatus()).isNull();
        assertThat(outcome.error()).isEqualTo("Connection refused");
    }

    @Test
    void malformedUrlIsReportedInsteadOfThrown() {
        ProbeOutcome outcome = probe.probe("not a url", 200, Duration.ofSeconds(2));

        assertThat(outcome.up()).isFalse();
        assertThat(outcome.error()).startsWith("Invalid URL");
    }
}
