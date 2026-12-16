package io.github.rubenoliveiras.healthmonitor.heartbeat;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rubenoliveiras.healthmonitor.support.StubServer;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class HeartbeatPingerTest {

    private static StubServer server;

    @BeforeAll
    static void start() {
        server = StubServer.start().respond("/ping", 200).respond("/gone", 404);
    }

    @AfterAll
    static void stop() {
        server.close();
    }

    private static HeartbeatPinger pinger(String url) {
        return new HeartbeatPinger(new HeartbeatProperties(url == null ? null : URI.create(url), Duration.ofSeconds(2)));
    }

    @Test
    void pingsTheConfiguredUrl() {
        assertThat(pinger(server.url("/ping")).ping()).isTrue();
        assertThat(server.requests()).anyMatch(r -> r.path().equals("/ping"));
    }

    @Test
    void doesNothingWithoutAUrl() {
        assertThat(pinger(null).ping()).isFalse();
    }

    @Test
    void reportsButDoesNotThrowOnErrors() {
        assertThat(pinger(server.url("/gone")).ping()).isFalse();
        assertThat(pinger("http://127.0.0.1:1/unreachable").ping()).isFalse();
    }
}
