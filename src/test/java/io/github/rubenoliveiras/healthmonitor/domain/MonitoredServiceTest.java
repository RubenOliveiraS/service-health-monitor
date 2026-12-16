package io.github.rubenoliveiras.healthmonitor.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class MonitoredServiceTest {

    private final MonitoredService service =
            new MonitoredService("api", "https://example.com/health", 200, Duration.ofSeconds(10), Instant.EPOCH);

    @Test
    void updateWithSameValuesReportsNoChange() {
        assertThat(service.update("https://example.com/health", 200, Duration.ofSeconds(10))).isFalse();
    }

    @Test
    void updateReportsChangedUrl() {
        assertThat(service.update("https://example.com/status", 200, Duration.ofSeconds(10))).isTrue();
        assertThat(service.getUrl()).isEqualTo("https://example.com/status");
    }

    @Test
    void updateReEnablesADisabledService() {
        service.disable();

        assertThat(service.update("https://example.com/health", 200, Duration.ofSeconds(10))).isTrue();
        assertThat(service.isEnabled()).isTrue();
    }

    @Test
    void incidentCannotBeResolvedTwice() {
        Incident incident = new Incident(service, Instant.EPOCH, "down");
        incident.resolve(Instant.EPOCH.plusSeconds(60));

        assertThat(incident.isOpen()).isFalse();
        assertThatThrownBy(() -> incident.resolve(Instant.EPOCH.plusSeconds(120)))
                .isInstanceOf(IllegalStateException.class);
    }
}
