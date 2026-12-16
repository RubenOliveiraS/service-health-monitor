package io.github.rubenoliveiras.healthmonitor.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

/** An endpoint being watched. Rows are kept in sync with the configured targets. */
@Entity
@Table(name = "monitored_service")
public class MonitoredService {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String name;

    @Column(nullable = false, length = 2048)
    private String url;

    @Column(name = "expected_status", nullable = false)
    private int expectedStatus;

    @Column(name = "timeout_ms", nullable = false)
    private long timeoutMs;

    /**
     * A target removed from configuration is disabled, not deleted, so its
     * history and incidents remain available.
     */
    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected MonitoredService() {
        // for JPA
    }

    public MonitoredService(String name, String url, int expectedStatus, Duration timeout, Instant createdAt) {
        this.name = name;
        this.createdAt = createdAt;
        this.enabled = true;
        update(url, expectedStatus, timeout);
    }

    /** Applies the configured values; returns true if anything changed. */
    public boolean update(String url, int expectedStatus, Duration timeout) {
        boolean changed = !url.equals(this.url)
                || expectedStatus != this.expectedStatus
                || timeout.toMillis() != this.timeoutMs
                || !this.enabled;
        this.url = url;
        this.expectedStatus = expectedStatus;
        this.timeoutMs = timeout.toMillis();
        this.enabled = true;
        return changed;
    }

    public void disable() {
        this.enabled = false;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getUrl() {
        return url;
    }

    public int getExpectedStatus() {
        return expectedStatus;
    }

    public Duration getTimeout() {
        return Duration.ofMillis(timeoutMs);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
