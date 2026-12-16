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

/**
 * A period during which a service was down. Opened and closed by the incident
 * logic (next step); the table exists from the first migration so the schema is stable.
 */
@Entity
@Table(name = "incident")
public class Incident {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_id", nullable = false, updatable = false)
    private MonitoredService service;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(length = 500)
    private String cause;

    protected Incident() {
        // for JPA
    }

    public Incident(MonitoredService service, Instant startedAt, String cause) {
        this.service = service;
        this.startedAt = startedAt;
        this.cause = cause;
    }

    public void resolve(Instant when) {
        if (resolvedAt != null) {
            throw new IllegalStateException("Incident " + id + " is already resolved");
        }
        this.resolvedAt = when;
    }

    public boolean isOpen() {
        return resolvedAt == null;
    }

    public Long getId() {
        return id;
    }

    public MonitoredService getService() {
        return service;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public String getCause() {
        return cause;
    }
}
