-- Services being watched. Disabled instead of deleted, to keep their history.
CREATE TABLE monitored_service (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(100)  NOT NULL UNIQUE,
    url             VARCHAR(2048) NOT NULL,
    expected_status INTEGER       NOT NULL CHECK (expected_status BETWEEN 100 AND 599),
    timeout_ms      BIGINT        NOT NULL CHECK (timeout_ms > 0),
    enabled         BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ   NOT NULL
);

-- One row per check. This is the table that grows; the index serves both
-- "latest result per service" and "results of the last N days".
CREATE TABLE check_result (
    id               BIGSERIAL PRIMARY KEY,
    service_id       BIGINT      NOT NULL REFERENCES monitored_service (id),
    checked_at       TIMESTAMPTZ NOT NULL,
    up               BOOLEAN     NOT NULL,
    http_status      INTEGER,
    response_time_ms BIGINT      NOT NULL CHECK (response_time_ms >= 0),
    error            VARCHAR(500)
);
CREATE INDEX idx_check_result_service_time ON check_result (service_id, checked_at DESC);
CREATE INDEX idx_check_result_time ON check_result (checked_at);

CREATE TABLE incident (
    id          BIGSERIAL PRIMARY KEY,
    service_id  BIGINT      NOT NULL REFERENCES monitored_service (id),
    started_at  TIMESTAMPTZ NOT NULL,
    resolved_at TIMESTAMPTZ,
    cause       VARCHAR(500),
    CHECK (resolved_at IS NULL OR resolved_at >= started_at)
);
-- At most one open incident per service, enforced by the database.
CREATE UNIQUE INDEX uq_incident_open_per_service ON incident (service_id) WHERE resolved_at IS NULL;
