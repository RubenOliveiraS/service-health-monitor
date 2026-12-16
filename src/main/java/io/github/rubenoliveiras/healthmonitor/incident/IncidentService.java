package io.github.rubenoliveiras.healthmonitor.incident;

import io.github.rubenoliveiras.healthmonitor.domain.CheckResult;
import io.github.rubenoliveiras.healthmonitor.domain.CheckResultRepository;
import io.github.rubenoliveiras.healthmonitor.domain.Incident;
import io.github.rubenoliveiras.healthmonitor.domain.IncidentRepository;
import io.github.rubenoliveiras.healthmonitor.domain.MonitoredService;
import io.github.rubenoliveiras.healthmonitor.domain.MonitoredServiceRepository;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns check results into incidents.
 *
 * <ul>
 *   <li>A successful check closes the service's open incident, if there is one.</li>
 *   <li>A failed check opens an incident when the last {@code failureThreshold} checks
 *       of that service all failed and no incident is open yet. The incident starts at
 *       the first failure of that streak, not at the moment it was confirmed.</li>
 * </ul>
 *
 * <p>Events are published inside the transaction; the alert listeners only receive them
 * after it commits, so nobody is told about an incident that was rolled back.
 */
@Service
public class IncidentService {

    private static final Logger log = LoggerFactory.getLogger(IncidentService.class);

    private final IncidentRepository incidents;
    private final CheckResultRepository results;
    private final MonitoredServiceRepository services;
    private final ApplicationEventPublisher events;
    private final int failureThreshold;

    public IncidentService(IncidentRepository incidents, CheckResultRepository results,
                           MonitoredServiceRepository services, ApplicationEventPublisher events,
                           IncidentProperties properties) {
        this.incidents = incidents;
        this.results = results;
        this.services = services;
        this.events = events;
        this.failureThreshold = properties.failureThreshold();
    }

    @Transactional
    public void process(List<CheckResult> checks) {
        for (CheckResult check : checks) {
            // The result was saved in another transaction: work with a managed reference.
            MonitoredService service = services.getReferenceById(check.getService().getId());
            Optional<Incident> open = incidents.findFirstByServiceAndResolvedAtIsNull(service);
            if (check.isUp()) {
                open.ifPresent(incident -> resolve(incident, check));
            } else if (open.isEmpty()) {
                openIfConfirmed(service);
            }
        }
    }

    private void resolve(Incident incident, CheckResult check) {
        incident.resolve(check.getCheckedAt());
        MonitoredService service = incident.getService();
        log.info("Service {} recovered after {}", service.getName(),
                Duration.between(incident.getStartedAt(), check.getCheckedAt()));
        events.publishEvent(new IncidentResolved(incident.getId(), service.getName(), service.getUrl(),
                incident.getStartedAt(), incident.getResolvedAt(), incident.getCause()));
    }

    private void openIfConfirmed(MonitoredService service) {
        List<CheckResult> latest = results.findByServiceOrderByCheckedAtDesc(service, Limit.of(failureThreshold));
        boolean confirmed = latest.size() == failureThreshold && latest.stream().noneMatch(CheckResult::isUp);
        if (!confirmed) {
            return;
        }
        CheckResult firstFailure = latest.getLast();
        String cause = latest.getFirst().getError();
        Incident incident = incidents.save(new Incident(service, firstFailure.getCheckedAt(), cause));
        log.warn("Service {} is down: {}", service.getName(), cause);
        events.publishEvent(new IncidentOpened(incident.getId(), service.getName(), service.getUrl(),
                incident.getStartedAt(), cause));
    }
}
