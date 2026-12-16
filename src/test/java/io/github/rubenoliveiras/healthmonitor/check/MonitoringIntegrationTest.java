package io.github.rubenoliveiras.healthmonitor.check;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rubenoliveiras.healthmonitor.domain.CheckResult;
import io.github.rubenoliveiras.healthmonitor.domain.CheckResultRepository;
import io.github.rubenoliveiras.healthmonitor.domain.Incident;
import io.github.rubenoliveiras.healthmonitor.domain.IncidentRepository;
import io.github.rubenoliveiras.healthmonitor.domain.MonitoredService;
import io.github.rubenoliveiras.healthmonitor.domain.MonitoredServiceRepository;
import io.github.rubenoliveiras.healthmonitor.support.PostgresTestBase;
import io.github.rubenoliveiras.healthmonitor.support.StubServer;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(properties = "monitor.scheduling.enabled=false")
class MonitoringIntegrationTest extends PostgresTestBase {

    private static final StubServer SERVER = StubServer.start()
            .respond("/health", 200)
            .respond("/broken", 500)
            .respond("/accepted", 202);

    @DynamicPropertySource
    static void targets(DynamicPropertyRegistry registry) {
        registry.add("monitor.targets[0].name", () -> "api");
        registry.add("monitor.targets[0].url", () -> SERVER.url("/health"));
        registry.add("monitor.targets[1].name", () -> "worker");
        registry.add("monitor.targets[1].url", () -> SERVER.url("/broken"));
        registry.add("monitor.targets[2].name", () -> "queue");
        registry.add("monitor.targets[2].url", () -> SERVER.url("/accepted"));
        registry.add("monitor.targets[2].expected-status", () -> 202);
        registry.add("monitor.targets[2].timeout", () -> "PT3S");
    }

    @Autowired
    private TargetSynchronizer synchronizer;
    @Autowired
    private CheckRunner runner;
    @Autowired
    private RetentionJob retention;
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
    void cleanDatabase() {
        incidents.deleteAll();
        results.deleteAll();
        services.deleteAll();
        synchronizer.synchronize();
    }

    @Test
    void configuredTargetsAreStoredWithDefaults() {
        MonitoredService api = services.findByName("api").orElseThrow();
        assertThat(api.getExpectedStatus()).isEqualTo(200);
        assertThat(api.getTimeout()).isEqualTo(Duration.ofSeconds(10));
        assertThat(api.isEnabled()).isTrue();

        MonitoredService queue = services.findByName("queue").orElseThrow();
        assertThat(queue.getExpectedStatus()).isEqualTo(202);
        assertThat(queue.getTimeout()).isEqualTo(Duration.ofSeconds(3));
    }

    @Test
    void synchronizingTwiceDoesNotDuplicateTargets() {
        synchronizer.synchronize();

        assertThat(services.count()).isEqualTo(3);
    }

    @Test
    void oneRunStoresOneResultPerService() {
        runner.runOnce();

        // Read back from the database (not the returned objects) to prove they were stored.
        Map<Long, String> nameById = services.findAll().stream()
                .collect(Collectors.toMap(MonitoredService::getId, MonitoredService::getName));
        Map<String, Boolean> upByName = results.findAll().stream()
                .collect(Collectors.toMap(r -> nameById.get(r.getService().getId()), CheckResult::isUp));
        assertThat(upByName).containsExactlyInAnyOrderEntriesOf(Map.of(
                "api", true,
                "worker", false,
                "queue", true));
    }

    @Test
    void latestResultIsAvailablePerService() {
        runner.runOnce();
        runner.runOnce();

        MonitoredService worker = services.findByName("worker").orElseThrow();
        CheckResult latest = results.findFirstByServiceOrderByCheckedAtDesc(worker).orElseThrow();
        assertThat(latest.isUp()).isFalse();
        assertThat(latest.getHttpStatus()).isEqualTo(500);
        assertThat(results.count()).isEqualTo(6);
    }

    @Test
    void targetRemovedFromConfigurationIsDisabledAndNoLongerChecked() {
        services.save(new MonitoredService("old-service", SERVER.url("/health"), 200,
                Duration.ofSeconds(5), Instant.now()));

        synchronizer.synchronize();
        List<CheckResult> run = runner.runOnce();

        assertThat(services.findByName("old-service").orElseThrow().isEnabled()).isFalse();
        assertThat(run).extracting(r -> r.getService().getName())
                .containsExactlyInAnyOrder("api", "worker", "queue");
    }

    @Test
    void retentionDeletesOnlyOldResults() {
        MonitoredService api = services.findByName("api").orElseThrow();
        Instant now = Instant.now();
        results.save(new CheckResult(api, now.minus(100, ChronoUnit.DAYS), true, 200, 12, null));
        results.save(new CheckResult(api, now.minus(1, ChronoUnit.DAYS), true, 200, 12, null));

        int deleted = retention.deleteExpired();

        assertThat(deleted).isEqualTo(1);
        assertThat(results.count()).isEqualTo(1);
    }

    @Test
    void databaseAllowsOnlyOneOpenIncidentPerService() {
        MonitoredService api = services.findByName("api").orElseThrow();
        incidents.saveAndFlush(new Incident(api, Instant.now(), "first"));

        assertThatThrownBy(() -> incidents.saveAndFlush(new Incident(api, Instant.now(), "second")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
