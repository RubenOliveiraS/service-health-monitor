package io.github.rubenoliveiras.healthmonitor.incident;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rubenoliveiras.healthmonitor.check.CheckRunner;
import io.github.rubenoliveiras.healthmonitor.check.TargetSynchronizer;
import io.github.rubenoliveiras.healthmonitor.domain.CheckResultRepository;
import io.github.rubenoliveiras.healthmonitor.domain.Incident;
import io.github.rubenoliveiras.healthmonitor.domain.IncidentRepository;
import io.github.rubenoliveiras.healthmonitor.domain.MonitoredServiceRepository;
import io.github.rubenoliveiras.healthmonitor.support.PostgresTestBase;
import io.github.rubenoliveiras.healthmonitor.support.RecordingAlertSender;
import io.github.rubenoliveiras.healthmonitor.support.StubServer;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The whole path: checks → incidents → alerts, with a service whose status the test controls. */
@SpringBootTest(properties = "monitor.scheduling.enabled=false")
class IncidentFlowIntegrationTest extends PostgresTestBase {

    private static final AtomicInteger STATUS = new AtomicInteger(200);
    private static final StubServer SERVER = StubServer.start().respond("/health", STATUS::get);

    @DynamicPropertySource
    static void targets(DynamicPropertyRegistry registry) {
        registry.add("monitor.targets[0].name", () -> "api");
        registry.add("monitor.targets[0].url", () -> SERVER.url("/health"));
    }

    @TestConfiguration
    static class Alerts {
        @Bean
        RecordingAlertSender recordingAlertSender() {
            return new RecordingAlertSender();
        }
    }

    @Autowired
    private CheckRunner runner;
    @Autowired
    private TargetSynchronizer synchronizer;
    @Autowired
    private RecordingAlertSender alerts;
    @Autowired
    private MonitoredServiceRepository services;
    @Autowired
    private CheckResultRepository results;
    @Autowired
    private IncidentRepository incidents;

    @AfterAll
    static void stopServer() {
        SERVER.close();
    }

    @BeforeEach
    void reset() {
        incidents.deleteAll();
        results.deleteAll();
        services.deleteAll();
        synchronizer.synchronize();
        alerts.clear();
        STATUS.set(200);
    }

    @Test
    void singleFailureDoesNotOpenAnIncident() {
        STATUS.set(503);
        runner.runOnce();

        assertThat(incidents.count()).isZero();
        assertThat(alerts.received()).isEmpty();
    }

    @Test
    void twoConsecutiveFailuresOpenOneIncidentFromTheFirstFailure() {
        STATUS.set(503);
        var first = runner.runOnce().getFirst();
        runner.runOnce();

        List<Incident> all = incidents.findAll();
        assertThat(all).hasSize(1);
        Incident incident = all.getFirst();
        assertThat(incident.isOpen()).isTrue();
        assertThat(incident.getStartedAt()).isEqualTo(first.getCheckedAt());
        assertThat(incident.getCause()).isEqualTo("Expected HTTP 200 but got 503");

        assertThat(alerts.received()).singleElement().isInstanceOfSatisfying(IncidentOpened.class, opened -> {
            assertThat(opened.serviceName()).isEqualTo("api");
            assertThat(opened.startedAt()).isEqualTo(first.getCheckedAt());
        });
    }

    @Test
    void failureSuccessFailureIsNotAnIncident() {
        STATUS.set(503);
        runner.runOnce();
        STATUS.set(200);
        runner.runOnce();
        STATUS.set(503);
        runner.runOnce();

        assertThat(incidents.count()).isZero();
    }

    @Test
    void furtherFailuresDoNotOpenAnotherIncidentOrAlertAgain() {
        STATUS.set(503);
        runner.runOnce();
        runner.runOnce();
        runner.runOnce();
        runner.runOnce();

        assertThat(incidents.count()).isEqualTo(1);
        assertThat(alerts.received()).hasSize(1);
    }

    @Test
    void firstSuccessResolvesTheIncidentAndSendsARecoveryAlert() {
        STATUS.set(503);
        runner.runOnce();
        runner.runOnce();
        STATUS.set(200);
        var recovery = runner.runOnce().getFirst();

        Incident incident = incidents.findAll().getFirst();
        assertThat(incident.isOpen()).isFalse();
        assertThat(incident.getResolvedAt()).isEqualTo(recovery.getCheckedAt());

        assertThat(alerts.received()).hasSize(2);
        assertThat(alerts.received().get(1)).isInstanceOfSatisfying(IncidentResolved.class, resolved -> {
            assertThat(resolved.serviceName()).isEqualTo("api");
            assertThat(resolved.downtime()).isPositive();
        });
    }

    @Test
    void aNewOutageAfterRecoveryOpensANewIncident() {
        STATUS.set(503);
        runner.runOnce();
        runner.runOnce();
        STATUS.set(200);
        runner.runOnce();
        STATUS.set(503);
        runner.runOnce();
        runner.runOnce();

        assertThat(incidents.findAll()).extracting(Incident::isOpen).containsExactlyInAnyOrder(false, true);
    }
}
