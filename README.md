# service-health-monitor

A Spring Boot service that checks the health endpoints of web services every minute,
stores every result in PostgreSQL, opens an incident when a service goes down,
emails when it goes down and when it recovers, and serves a public status page and a
REST API. It ships as a multi-architecture Docker image and runs on Kubernetes (k3s),
on an ARM machine in Oracle Cloud created with Terraform, with HTTPS and nightly
backups.

![Status page](docs/status-page.png)

*The screenshot shows made-up sample data, not real measurements of these services.*

It lives outside the services it watches on purpose: a monitor that runs on the same
platform as the app goes down with it and cannot report the outage.

## How it works

1. **Targets** come from configuration and are kept in sync with the
   `monitored_service` table at startup (new ones added, changed ones updated, removed
   ones disabled but kept with their history).
2. **Every interval** it sends one `GET` to each enabled target in parallel (virtual
   threads) and stores whether the exact expected status arrived in time, the response
   time and, if not, why (timeout, connection refused, wrong status…). Redirects are
   not followed: a health endpoint that starts redirecting counts as a failure.
3. **Incidents**: when the last N checks of a service (2 by default) have all failed,
   an incident is opened, starting at the first failure of that streak. The first
   successful check closes it. PostgreSQL guarantees at most one open incident per
   service (partial unique index).
4. **Alerts** are sent only after the incident has been committed to the database:
   always to the log, and by email through Brevo's API when configured. A failing
   channel is logged and never stops the monitoring.
5. **Heartbeat**: after every complete run it pings an external "dead man's switch"
   (for example healthchecks.io), so an outage of the monitor itself is noticed too.
6. **Retention**: results older than 90 days are deleted once a day.
7. **Status page**: a small TypeScript page served by the monitor itself (same origin
   as the API, so no CORS). It shows the overall state, 90 daily bars per service and
   the recent incidents, refreshes every minute and follows the browser's language
   (English or Spanish) and light or dark mode.

## REST API

Interactive documentation at `/swagger-ui.html` (OpenAPI JSON at `/v3/api-docs`).

| Method and path | Access | Returns |
|---|---|---|
| `GET /` | public | The status page |
| `GET /api/status` | public | Overall state and, per service: state, last check, response time, uptime over 24 h and 90 days |
| `GET /api/services/{name}/uptime?days=90` | public | Uptime per UTC day (every day of the range, also days without data) |
| `GET /api/incidents?service=&page=&size=` | public | Incidents, newest first, paginated |
| `GET /api/admin/services` | admin | Every service with its URL, settings and last error |
| `POST /api/admin/checks` | admin | Runs the checks now (409 if a run is already in progress) |
| `GET /actuator/health` | public | Health of the monitor itself |
| `GET /actuator/health/liveness`, `/readiness` | public | The groups Kubernetes probes (readiness includes the database) |

Public endpoints never expose URLs or raw error messages; those are for the admin
endpoints only. Errors are returned as RFC 9457 problem details. Anything not listed
above is denied.

## Stack

- **Service:** Java 21 · Spring Boot 4 · Spring Data JPA / Hibernate · Flyway ·
  PostgreSQL 16 · Spring Security · springdoc-openapi
- **Status page:** TypeScript · Vite · no framework (plain DOM, under 6 kB gzipped)
- **Tests:** JUnit 5 · AssertJ · MockMvc · Testcontainers · Vitest · jsdom
- **Delivery:** Docker (multi-stage, non-root, amd64 and arm64) · Kubernetes (k3s) with
  Kustomize · cert-manager and Let's Encrypt · GitHub Actions · GitHub Container Registry
- **Infrastructure:** Terraform · Oracle Cloud (Always Free ARM machine, Object Storage)

## Running it

### With Docker

```bash
docker build -t service-health-monitor .
docker run -p 8080:8080 \
  -e DATABASE_URL=jdbc:postgresql://db.example.com:5432/health_monitor \
  -e DATABASE_USER=health_monitor -e DATABASE_PASSWORD=... \
  -e MONITOR_TARGETS_0_NAME=api -e MONITOR_TARGETS_0_URL=https://api.example.com/health \
  service-health-monitor
```

The image builds the page and the service in separate stages and runs on a JRE only,
as a fixed non-root user (10001) that cannot write the application files, with the
heap sized from the container's memory limit (`MaxRAMPercentage=75`) and a Docker
health check on `/actuator/health`. The application is unpacked into Spring Boot's
layers, so a new release only changes the small layer with the code, not the
dependencies.

It is published for `linux/amd64` and `linux/arm64`. The build stages always run on
the machine doing the build and only the final stage, which runs no commands, is made
per architecture, so the ARM image is built without emulation.

### On Kubernetes

```bash
docker build -t service-health-monitor:local .
docker save service-health-monitor:local | sudo k3s ctr images import -
kubectl apply -k k8s/overlays/local     # then open http://status.localhost/
```

[`k8s/README.md`](k8s/README.md) explains each piece (probes, network policies, Pod
Security, the database volume, HTTPS, backups).

### In Oracle Cloud

[`infra/README.md`](infra/README.md) is the step-by-step guide to the real deployment:
Terraform creates the network, the firewall, the ARM machine (which installs k3s and
cert-manager on its first boot) and the backup bucket; then the production overlay
goes on top.

### From the source

Requirements: Java 21, Node 22 and a PostgreSQL database.

```bash
(cd web && npm ci && npm run build)   # builds the page into src/main/resources/static

export DATABASE_URL=jdbc:postgresql://localhost:5432/health_monitor
export DATABASE_USER=health_monitor
export DATABASE_PASSWORD=...

export MONITOR_TARGETS_0_NAME=api
export MONITOR_TARGETS_0_URL=https://api.example.com/health
export MONITOR_TARGETS_1_NAME=scheduler
export MONITOR_TARGETS_1_URL=https://api.example.com/health/scheduler

# Optional
export MONITOR_ADMIN_PASSWORD=...                       # at least 12 characters
export MONITOR_ALERTS_EMAIL_API_KEY=...                 # Brevo API key
export MONITOR_ALERTS_EMAIL_FROM=monitor@example.com
export MONITOR_ALERTS_EMAIL_TO=ops@example.com,dev@example.com
export MONITOR_HEARTBEAT_URL=https://hc-ping.com/<uuid>
export MONITOR_STATUS_PAGE_TITLE="Example status"

./mvnw spring-boot:run
```

To work on the page, run the service as above and `npm run dev` in `web/`: Vite serves
the page with live reload and sends `/api` to the service on port 8080.

| Setting | Default | Meaning |
|---|---|---|
| `monitor.interval` | `PT60S` | Time between the end of one run and the start of the next |
| `monitor.default-timeout` | `PT10S` | Per-request timeout when a target does not set one |
| `monitor.retention` | `P90D` | How long check results are kept |
| `monitor.targets[n].name` | — | Unique, stable name of the target |
| `monitor.targets[n].url` | — | URL to request |
| `monitor.targets[n].expected-status` | `200` | Status code that counts as "up" |
| `monitor.targets[n].timeout` | default timeout | Per-target timeout |
| `monitor.incidents.failure-threshold` | `2` | Consecutive failures that open an incident |
| `monitor.admin.username` / `password` | `admin` / none | Admin credentials; without a password the admin endpoints are closed |
| `monitor.alerts.email.api-key`, `from`, `to` | none | Email alerts through Brevo; off unless all three are set |
| `monitor.heartbeat.url` | none | URL pinged after every complete run |
| `monitor.status-page.title` | `Service status` | Title of the status page |
| `spring.datasource.hikari.connection-timeout` | `5000` | Milliseconds to wait for a database connection before failing |

Secrets (admin password, Brevo key) belong in environment variables, never in files.

When the database is down, requests fail after 5 seconds instead of hanging for the
default 30, and the readiness group reports the monitor as not ready until it is back.

## Tests

```bash
./mvnw verify                          # service: 47 tests
cd web && npm ci && npm test           # status page: 32 tests
cd infra/oci && terraform init && terraform test   # infrastructure: 8 checks of the plan
```

Integration tests run against a real PostgreSQL started with Testcontainers
(Docker required). Without Docker, point them at an empty database instead:

```bash
TEST_DATABASE_URL=jdbc:postgresql://localhost:5432/health_monitor_test \
TEST_DATABASE_USER=postgres ./mvnw verify
```

HTTP calls (checks, Brevo, heartbeat) are tested against a local stub server, so no
test needs the internet. The Terraform tests use mocked providers, so they need no
cloud account either. The page is tested with Vitest: the formatting rules, both
languages, and the rendering in jsdom, including that names from the API can never be
read as HTML.

The page's dependencies are locked with npm 11. npm 10 (bundled with Node 22) installs
them fine with `npm ci`, but fails to add or update them; use `npx npm@11 install` for
that.

## Continuous integration

`.github/workflows/ci.yml` runs five jobs:

1. **web**: type check, tests and build of the page.
2. **backend**: `./mvnw verify`, with PostgreSQL in Testcontainers.
3. **manifests**: renders both Kubernetes overlays and validates them, and the cluster
   add-ons, against the Kubernetes schemas and those of cert-manager, Traefik and k3s
   with kubeconform (downloaded at a fixed version and checked against its SHA-256).
4. **terraform**: `fmt`, `init` with the committed lock file, `validate` and the tests.
5. **image**: once web, backend and manifests pass, builds the Docker image (layers cached between
   runs), starts it next to a PostgreSQL container and checks the health endpoint, the
   page and the API, and that it does not run as root. On `main` (a push, or a run started
   by hand) it builds it for amd64 and arm64 and pushes it to
   `ghcr.io/rubenoliveiras/service-health-monitor`, tagged with the commit SHA and `latest`.

Every action is pinned to a full commit SHA, not a tag, so a moved tag cannot change
what runs.

Actions minutes are limited for private repositories, so while this one is private the
jobs run only when started by hand (Actions → CI → Run workflow); once public, they run
on every push and pull request.

## Security

- Public endpoints are read-only and never expose target URLs or error messages.
- The admin endpoints need HTTP Basic credentials; everything not listed is denied.
- The page is built with DOM calls and `textContent` only, never `innerHTML`, and is
  served with a strict Content Security Policy (scripts, styles and requests from the
  same origin only, no framing).
- Hashed files under `/assets` are cached for a year; `index.html` is never cached, so
  a new release is picked up at once.
- In production: HTTPS only (plain HTTP is redirected) with HSTS; SSH open only to the
  administrator's address; the Kubernetes API not public; Secrets encrypted at rest.
- Backups go to a bucket through a URL that can only add files, and each backup is
  locked for 30 days, so someone who takes over the cluster cannot destroy them.

## Limitations

- One instance at a time: two instances would both run the checks. Running several
  would need a shared lock (for example ShedLock on the database).
- Alerts are sent synchronously after the commit, so a slow email provider delays the
  next run by up to its timeout (10 s).
- On Kubernetes, a deploy stops the old pod before starting the new one (the single
  instance rule above), so the page is down for a few seconds.
- It runs on a single machine: if it fails, the page is down until it is replaced and
  the last backup restored.

## Roadmap

1. ~~Targets, scheduled checks, results in PostgreSQL, retention~~
2. ~~Incidents, email alerts, heartbeat, REST API with Spring Security and OpenAPI~~
3. ~~Public status page (TypeScript), Docker image and CI with GitHub Actions~~
4. ~~Kubernetes manifests (k3s, Kustomize), multi-architecture image, manifest checks in CI~~
5. ~~Infrastructure in Terraform (a k3s machine on Oracle Cloud), HTTPS, database backups~~
6. The real deployment for OuScouting, then automatic deploys (GitOps)

## License

[MIT](LICENSE).
