package io.github.rubenoliveiras.healthmonitor.check;

import io.github.rubenoliveiras.healthmonitor.domain.CheckResult;
import io.github.rubenoliveiras.healthmonitor.domain.CheckResultRepository;
import io.github.rubenoliveiras.healthmonitor.domain.MonitoredService;
import io.github.rubenoliveiras.healthmonitor.domain.MonitoredServiceRepository;
import io.github.rubenoliveiras.healthmonitor.heartbeat.HeartbeatPinger;
import io.github.rubenoliveiras.healthmonitor.incident.IncidentService;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Checks every enabled service once per interval.
 *
 * <p>Probes run in parallel on virtual threads, so one slow service does not delay
 * the others; results are written together afterwards and then turned into
 * incidents. A fixed delay (rather than a
 * fixed rate) guarantees that two runs never overlap.
 */
@Component
public class CheckRunner {

    private static final Logger log = LoggerFactory.getLogger(CheckRunner.class);

    private final MonitoredServiceRepository services;
    private final CheckResultRepository results;
    private final HttpHealthProbe probe;
    private final IncidentService incidents;
    private final HeartbeatPinger heartbeat;
    private final Clock clock;
    /** Scheduled runs never overlap each other, but a manual run could overlap one. */
    private final ReentrantLock running = new ReentrantLock();

    public CheckRunner(MonitoredServiceRepository services, CheckResultRepository results,
                       HttpHealthProbe probe, IncidentService incidents, HeartbeatPinger heartbeat,
                       Clock clock) {
        this.services = services;
        this.results = results;
        this.probe = probe;
        this.incidents = incidents;
        this.heartbeat = heartbeat;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${monitor.interval}", initialDelayString = "${monitor.initial-delay:PT5S}")
    public void scheduledRun() {
        try {
            runOnce();
            // Only after a complete run: results stored and incidents updated.
            heartbeat.ping();
        } catch (RuntimeException e) {
            // Never let one failed run (e.g. the database restarting) stop future runs.
            log.error("Check run failed", e);
        }
    }

    /** Checks all enabled services, stores one result per service and updates incidents. */
    public List<CheckResult> runOnce() {
        running.lock();
        try {
            return doRun();
        } finally {
            running.unlock();
        }
    }

    /** For manual runs: runs now, or returns empty if a run is already in progress. */
    public Optional<List<CheckResult>> runNowIfIdle() {
        if (!running.tryLock()) {
            return Optional.empty();
        }
        try {
            return Optional.of(doRun());
        } finally {
            running.unlock();
        }
    }

    private List<CheckResult> doRun() {
        List<MonitoredService> targets = services.findByEnabledTrueOrderByNameAsc();
        if (targets.isEmpty()) {
            return List.of();
        }
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<CheckResult>> pending = targets.stream()
                    .map(service -> executor.submit(() -> check(service)))
                    .toList();
            List<CheckResult> checked = pending.stream().map(CheckRunner::await).toList();
            List<CheckResult> saved = results.saveAll(checked);
            incidents.process(saved);
            long down = saved.stream().filter(r -> !r.isUp()).count();
            if (down > 0) {
                log.warn("{} of {} services down", down, saved.size());
            }
            return saved;
        }
    }

    private CheckResult check(MonitoredService service) {
        Instant checkedAt = clock.instant();
        ProbeOutcome outcome = probe.probe(service.getUrl(), service.getExpectedStatus(), service.getTimeout());
        return new CheckResult(service, checkedAt, outcome.up(), outcome.httpStatus(),
                outcome.responseTimeMs(), outcome.error());
    }

    private static CheckResult await(Future<CheckResult> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for checks", e);
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException("Check failed unexpectedly", e.getCause());
        }
    }
}
