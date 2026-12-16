# service-health-monitor

A small Spring Boot service that checks the health endpoints of web services every
minute, stores every result in PostgreSQL and (next step) opens and closes incidents
when a service goes down and comes back.

It lives outside the services it watches on purpose: a monitor that runs on the same
platform as the app goes down with it and cannot report the outage.

## What it does today

- Reads the list of targets from configuration and keeps the `monitored_service`
  table in sync at startup (new targets are added, changed ones updated, removed ones
  disabled but kept with their history).
- Every interval, sends one `GET` to each enabled target in parallel (virtual threads)
  and records whether it answered the expected status code, the response time and the
  reason when it did not (timeout, connection refused, wrong status…). Redirects are
  not followed: a health endpoint that starts redirecting is treated as a failure.
- Deletes results older than the retention period (90 days by default) once a day.
- The schema is managed by Flyway; Hibernate only validates it. PostgreSQL enforces at
  most one open incident per service with a partial unique index.

## Stack

Java 21 · Spring Boot 4 · Spring Data JPA / Hibernate · Flyway · PostgreSQL 16 ·
JUnit 5 · AssertJ · Testcontainers

## Running it

Requirements: Java 21 and a PostgreSQL database.

```bash
export DATABASE_URL=jdbc:postgresql://localhost:5432/health_monitor
export DATABASE_USER=health_monitor
export DATABASE_PASSWORD=...

export MONITOR_TARGETS_0_NAME=api
export MONITOR_TARGETS_0_URL=https://api.example.com/health
export MONITOR_TARGETS_1_NAME=scheduler
export MONITOR_TARGETS_1_URL=https://api.example.com/health/scheduler

./mvnw spring-boot:run
```

| Setting | Default | Meaning |
|---|---|---|
| `monitor.interval` | `PT60S` | Time between the end of one run and the start of the next |
| `monitor.default-timeout` | `PT10S` | Per-request timeout when a target does not set one |
| `monitor.retention` | `P90D` | How long check results are kept |
| `monitor.targets[n].name` | — | Unique, stable name of the target |
| `monitor.targets[n].url` | — | URL to request |
| `monitor.targets[n].expected-status` | `200` | Status code that counts as "up" |
| `monitor.targets[n].timeout` | default timeout | Per-target timeout |

## Tests

```bash
./mvnw verify
```

Integration tests run against a real PostgreSQL started with Testcontainers (Docker
required). Without Docker, point them at an empty database instead:

```bash
TEST_DATABASE_URL=jdbc:postgresql://localhost:5432/health_monitor_test \
TEST_DATABASE_USER=postgres ./mvnw verify
```

HTTP checks are tested against a local stub server, so no test needs the internet.

## Roadmap

1. ~~Targets, scheduled checks, results in PostgreSQL, retention~~ (done)
2. Incidents (two failed checks in a row open one, a successful check closes it),
   email alerts, REST API for current status, incidents and 90-day uptime,
   OpenAPI documentation, and a dead man's switch ping so the monitor's own outages
   are noticed
3. Public status page (TypeScript), Docker image and CI with GitHub Actions
4. Deployment on Kubernetes (k3s) with infrastructure defined in Terraform
