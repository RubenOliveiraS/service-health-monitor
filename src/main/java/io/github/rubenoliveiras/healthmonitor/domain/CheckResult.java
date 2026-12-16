package io.github.rubenoliveiras.healthmonitor.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/** The outcome of one request to one service. Immutable once written. */
@Entity
@Table(name = "check_result")
public class CheckResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_id", nullable = false, updatable = false)
    private MonitoredService service;

    @Column(name = "checked_at", nullable = false, updatable = false)
    private Instant checkedAt;

    @Column(nullable = false, updatable = false)
    private boolean up;

    /** Null when no HTTP response arrived (timeout, DNS, connection refused). */
    @Column(name = "http_status", updatable = false)
    private Integer httpStatus;

    @Column(name = "response_time_ms", nullable = false, updatable = false)
    private long responseTimeMs;

    @Column(length = 500, updatable = false)
    private String error;

    protected CheckResult() {
        // for JPA
    }

    public CheckResult(MonitoredService service, Instant checkedAt, boolean up,
                       Integer httpStatus, long responseTimeMs, String error) {
        this.service = service;
        this.checkedAt = checkedAt;
        this.up = up;
        this.httpStatus = httpStatus;
        this.responseTimeMs = responseTimeMs;
        this.error = error;
    }

    public Long getId() {
        return id;
    }

    public MonitoredService getService() {
        return service;
    }

    public Instant getCheckedAt() {
        return checkedAt;
    }

    public boolean isUp() {
        return up;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public long getResponseTimeMs() {
        return responseTimeMs;
    }

    public String getError() {
        return error;
    }
}
