package io.github.rubenoliveiras.healthmonitor.api;

import io.github.rubenoliveiras.healthmonitor.api.ApiModels.AdminServiceView;
import io.github.rubenoliveiras.healthmonitor.api.ApiModels.DailyUptime;
import io.github.rubenoliveiras.healthmonitor.api.ApiModels.IncidentView;
import io.github.rubenoliveiras.healthmonitor.api.ApiModels.OverallState;
import io.github.rubenoliveiras.healthmonitor.api.ApiModels.PageResponse;
import io.github.rubenoliveiras.healthmonitor.api.ApiModels.ServiceState;
import io.github.rubenoliveiras.healthmonitor.api.ApiModels.ServiceStatus;
import io.github.rubenoliveiras.healthmonitor.api.ApiModels.StatusResponse;
import io.github.rubenoliveiras.healthmonitor.api.ApiModels.UptimeResponse;
import io.github.rubenoliveiras.healthmonitor.domain.CheckResult;
import io.github.rubenoliveiras.healthmonitor.domain.CheckResultRepository;
import io.github.rubenoliveiras.healthmonitor.domain.DailyCount;
import io.github.rubenoliveiras.healthmonitor.domain.Incident;
import io.github.rubenoliveiras.healthmonitor.domain.IncidentRepository;
import io.github.rubenoliveiras.healthmonitor.domain.MonitoredService;
import io.github.rubenoliveiras.healthmonitor.domain.MonitoredServiceRepository;
import io.github.rubenoliveiras.healthmonitor.domain.UptimeCount;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of the API. Read-only transactions: no dirty checking, no accidental writes. */
@Service
@Transactional(readOnly = true)
public class StatusQueryService {

    private final MonitoredServiceRepository services;
    private final CheckResultRepository results;
    private final IncidentRepository incidents;
    private final Clock clock;
    private final StatusPageProperties page;

    public StatusQueryService(MonitoredServiceRepository services, CheckResultRepository results,
                              IncidentRepository incidents, Clock clock, StatusPageProperties page) {
        this.services = services;
        this.results = results;
        this.incidents = incidents;
        this.clock = clock;
        this.page = page;
    }

    public StatusResponse status() {
        Instant now = clock.instant();
        List<MonitoredService> enabled = services.findByEnabledTrueOrderByNameAsc();
        Map<Long, Incident> openByService = incidents.findByResolvedAtIsNull().stream()
                .collect(Collectors.toMap(i -> i.getService().getId(), Function.identity()));
        Map<Long, UptimeCount> day = byService(results.countPerServiceSince(now.minus(Duration.ofHours(24))));
        Map<Long, UptimeCount> quarter = byService(results.countPerServiceSince(now.minus(Duration.ofDays(90))));

        List<ServiceStatus> statuses = new ArrayList<>();
        for (MonitoredService service : enabled) {
            // One small query per service; fine for the handful of services a monitor watches.
            Optional<CheckResult> latest = results.findFirstByServiceOrderByCheckedAtDesc(service);
            Incident open = openByService.get(service.getId());
            ServiceState state = open != null ? ServiceState.DOWN
                    : latest.isPresent() ? ServiceState.UP : ServiceState.UNKNOWN;
            statuses.add(new ServiceStatus(
                    service.getName(),
                    state,
                    latest.map(CheckResult::getCheckedAt).orElse(null),
                    latest.map(CheckResult::getResponseTimeMs).orElse(null),
                    percentage(day.get(service.getId())),
                    percentage(quarter.get(service.getId())),
                    open == null ? null : open.getStartedAt()));
        }
        return new StatusResponse(page.title(), overall(statuses), now, statuses);
    }

    public UptimeResponse uptime(String name, int days) {
        MonitoredService service = find(name);
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        LocalDate first = today.minusDays(days - 1L);
        Map<LocalDate, DailyCount> counted = results
                .countPerDay(service.getId(), first.atStartOfDay(ZoneOffset.UTC).toInstant()).stream()
                .collect(Collectors.toMap(DailyCount::getDay, Function.identity()));

        // Every day of the range is returned, also days without data, so a client can
        // draw the bars without working out the gaps.
        List<DailyUptime> daily = new ArrayList<>();
        long totalChecks = 0;
        long totalUp = 0;
        for (LocalDate day = first; !day.isAfter(today); day = day.plusDays(1)) {
            DailyCount count = counted.get(day);
            long checks = count == null ? 0 : count.getChecks();
            long up = count == null ? 0 : count.getUpChecks();
            totalChecks += checks;
            totalUp += up;
            daily.add(new DailyUptime(day, checks, up, percentage(checks, up)));
        }
        return new UptimeResponse(service.getName(), days, percentage(totalChecks, totalUp), daily);
    }

    public PageResponse<IncidentView> incidents(String serviceName, int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size);
        Page<Incident> found = serviceName == null
                ? incidents.findAllByOrderByStartedAtDesc(pageRequest)
                : incidents.findByServiceOrderByStartedAtDesc(find(serviceName), pageRequest);
        Instant now = clock.instant();
        return PageResponse.of(found.map(incident -> toView(incident, now)));
    }

    public List<AdminServiceView> adminServices() {
        Map<Long, Incident> openByService = incidents.findByResolvedAtIsNull().stream()
                .collect(Collectors.toMap(i -> i.getService().getId(), Function.identity()));
        return services.findAllByOrderByNameAsc().stream().map(service -> {
            Optional<CheckResult> latest = results.findFirstByServiceOrderByCheckedAtDesc(service);
            Incident open = openByService.get(service.getId());
            return new AdminServiceView(service.getName(), service.getUrl(), service.getExpectedStatus(),
                    service.getTimeout().toMillis(), service.isEnabled(),
                    latest.map(CheckResult::getCheckedAt).orElse(null),
                    latest.map(CheckResult::isUp).orElse(null),
                    latest.map(CheckResult::getHttpStatus).orElse(null),
                    latest.map(CheckResult::getResponseTimeMs).orElse(null),
                    latest.map(CheckResult::getError).orElse(null),
                    open == null ? null : open.getCause());
        }).toList();
    }

    private MonitoredService find(String name) {
        return services.findByName(name).orElseThrow(() -> new ServiceNotFoundException(name));
    }

    private static IncidentView toView(Incident incident, Instant now) {
        Instant end = incident.isOpen() ? now : incident.getResolvedAt();
        return new IncidentView(incident.getId(), incident.getService().getName(), incident.getStartedAt(),
                incident.getResolvedAt(), incident.isOpen(),
                Duration.between(incident.getStartedAt(), end).toSeconds());
    }

    private static OverallState overall(List<ServiceStatus> statuses) {
        long known = statuses.stream().filter(s -> s.state() != ServiceState.UNKNOWN).count();
        long down = statuses.stream().filter(s -> s.state() == ServiceState.DOWN).count();
        if (known == 0) {
            return OverallState.UNKNOWN;
        }
        if (down == 0) {
            return OverallState.OPERATIONAL;
        }
        return down == known ? OverallState.MAJOR_OUTAGE : OverallState.PARTIAL_OUTAGE;
    }

    private static Map<Long, UptimeCount> byService(List<UptimeCount> counts) {
        return counts.stream().collect(Collectors.toMap(UptimeCount::serviceId, Function.identity()));
    }

    private static Double percentage(UptimeCount count) {
        return count == null ? null : percentage(count.checks(), count.upChecks());
    }

    /** Rounded to two decimals; null when there is nothing to measure. */
    static Double percentage(long checks, long up) {
        if (checks == 0) {
            return null;
        }
        return Math.round(10_000.0 * up / checks) / 100.0;
    }
}
