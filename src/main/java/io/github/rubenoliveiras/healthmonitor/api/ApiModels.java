package io.github.rubenoliveiras.healthmonitor.api;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Page;

/**
 * JSON shapes of the API. They are separate from the JPA entities on purpose: the
 * database can change without breaking clients, and the public endpoints only expose
 * what a public status page should show (no URLs, no raw error messages).
 */
public final class ApiModels {

    private ApiModels() {
    }

    public enum ServiceState { UP, DOWN, UNKNOWN }

    public enum OverallState { OPERATIONAL, PARTIAL_OUTAGE, MAJOR_OUTAGE, UNKNOWN }

    /**
     * @param state      DOWN while an incident is open; a single failed check does not
     *                   count until it is confirmed, so the page does not flicker
     * @param downSince  start of the open incident, if any
     * @param uptime24h  percentage of successful checks, null without data
     */
    public record ServiceStatus(String name, ServiceState state, Instant lastCheckedAt,
                                Long lastResponseTimeMs, Double uptime24h, Double uptime90d,
                                Instant downSince) {
    }

    /** @param title the status page title, from {@code monitor.status-page.title} */
    public record StatusResponse(String title, OverallState overall, Instant generatedAt,
                                 List<ServiceStatus> services) {
    }

    /** @param uptime percentage, null for a day without checks */
    public record DailyUptime(LocalDate day, long checks, long upChecks, Double uptime) {
    }

    public record UptimeResponse(String service, int days, Double uptime, List<DailyUptime> daily) {
    }

    public record IncidentView(long id, String service, Instant startedAt, Instant resolvedAt,
                               boolean open, long durationSeconds) {
    }

    /** A stable page format, instead of serializing Spring's internal Page class. */
    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

        public static <T> PageResponse<T> of(Page<T> page) {
            return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(),
                    page.getTotalElements(), page.getTotalPages());
        }
    }

    /** Full details, for the authenticated admin endpoints only. */
    public record AdminServiceView(String name, String url, int expectedStatus, long timeoutMs, boolean enabled,
                                   Instant lastCheckedAt, Boolean lastUp, Integer lastHttpStatus,
                                   Long lastResponseTimeMs, String lastError, String openIncidentCause) {
    }

    public record CheckView(String service, boolean up, Integer httpStatus, long responseTimeMs, String error) {
    }
}
