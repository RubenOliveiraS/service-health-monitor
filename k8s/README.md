# Kubernetes

Manifests to run the monitor and its PostgreSQL database on a single-node
[k3s](https://k3s.io) cluster, written with Kustomize: a `base` with everything shared,
a reusable component for backups, and one overlay per place it runs. The machine and
the cluster itself are created with Terraform: see [`infra/`](../infra/README.md).

```
k8s/
├── base/
│   ├── namespace.yaml          namespace with the "restricted" Pod Security level
│   ├── monitor.yaml            Deployment + Service of the monitor
│   ├── postgres.yaml           StatefulSet + headless Service of PostgreSQL
│   ├── ingress.yaml            Ingress for the status page (Traefik)
│   └── network-policies.yaml   who may talk to whom
├── components/
│   └── backup/                 nightly pg_dump uploaded to a URL (Object Storage)
├── cluster/
│   └── cert-manager.yaml       cluster add-on: certificates from Let's Encrypt
└── overlays/
    ├── local/                  your own machine: local image, test passwords
    └── production/             GHCR image, real secrets, HTTPS, backups
```

`kubectl kustomize k8s/overlays/<name>` prints what an overlay produces without
applying it.

## Running it on your machine

You need Docker, `kubectl` and a k3s cluster; k3d (k3s inside Docker) works too.

```bash
docker build -t service-health-monitor:local .

# k3s: hand the image to the cluster's containerd
docker save service-health-monitor:local | sudo k3s ctr images import -
# k3d: k3d image import service-health-monitor:local -c <cluster>

kubectl apply -k k8s/overlays/local
kubectl -n health-monitor rollout status deployment/monitor
```

Then open <http://status.localhost/> (browsers send every `*.localhost` name to your
own machine). With k3d, create the cluster with `-p "80:80@loadbalancer"` so port 80
reaches Traefik.

The local overlay watches the monitor itself and `example.com`, and uses fixed test
passwords that are fine on your laptop and nowhere else. To remove everything,
database volume included: `kubectl delete -k k8s/overlays/local`.

## Deploying it for real

[`infra/README.md`](../infra/README.md) goes through it step by step, from creating
the machine to checking the first backup. In short, the production overlay needs:

1. **cert-manager** in the cluster (`cluster/cert-manager.yaml`; the machine created by
   `infra/oci` installs it on its first boot).
2. **Two secret files** next to its `kustomization.yaml`, copied from the `.example`
   files: `secrets.env` (passwords, alerts) and `backup.env` (the backup upload URL).
   Both are ignored by git; Kustomize turns them into Secrets when you apply.
3. **The image tag**: set `newTag` to the commit to deploy (CI tags every image it
   pushes with its commit SHA). Rolling back is putting the previous SHA back.
4. **Access to the image**: while the package on GHCR is private, create a
   `docker-registry` Secret with a token that can read packages and add it as
   `imagePullSecrets` to the Deployment. Once the package is public nothing is needed.
5. **DNS**: the host in the Ingress (`estado.ouscouting.com`) must point at the machine.

Then `kubectl apply -k k8s/overlays/production`.

Targets and the page title are in `overlays/production/config.env`. Changing them and
applying again restarts the monitor with the new values: generated ConfigMaps and
Secrets get a hash of their content in their name, so a change is a new name, and a
new name in the Deployment is a new rollout.

## What each piece does

**Monitor (Deployment, one replica).** Only one instance may run, or both would run
the checks, so the update strategy is `Recreate`: the old pod stops before the new one
starts. A deploy means a few seconds without the page, which is acceptable here and
avoids two monitors checking at once.

- An init container waits until PostgreSQL accepts connections, so the app does not
  start, fail on its migrations and restart in a loop while the database boots.
- Three probes, on the health groups Spring Boot exposes:

  | Probe | Endpoint | What it decides |
  |---|---|---|
  | startup | `/actuator/health/liveness` | Gives the JVM up to 2 minutes to start before the other probes count |
  | liveness | `/actuator/health/liveness` | Restarts the container if the app stops answering |
  | readiness | `/actuator/health/readiness` | Takes the pod out of the Service while it cannot serve |

  Readiness includes the database and liveness does not, on purpose: when PostgreSQL
  goes down the monitor is taken out of the Service (the page answers 503) but is not
  restarted, because restarting it would not bring the database back. When the
  database returns, the pod is ready again by itself.
- Memory: 512 MiB requested, 768 MiB limit, and the JVM sizes its heap to 75% of the
  limit. There is no CPU limit, so start-up can use spare CPU instead of being
  throttled.

**PostgreSQL (StatefulSet).** One pod with a 5 GiB volume claim (`local-path` on k3s,
so the data lives on the node's disk and survives restarts and redeploys). The
headless Service gives it the stable name `postgres` inside the namespace.

**Ingress.** Traefik, which k3s ships with, sends requests for the host to the
monitor's Service.

**HTTPS (production).** The Ingress asks cert-manager for a certificate
(`cert-manager.io/issuer`), and cert-manager obtains it from Let's Encrypt and renews
it before it expires. Let's Encrypt checks the domain by fetching a token over plain
HTTP from a short-lived solver pod, so a network policy lets the ingress controller
reach those pods. A Traefik middleware redirects plain HTTP to HTTPS; it is attached to
the application's Ingress only, so the token stays reachable over HTTP. Behind Traefik,
Spring Boot sees that the request came over HTTPS and adds the
`Strict-Transport-Security` header.

**Backups (production, `components/backup`).** A CronJob runs every night at 03:17
(Madrid time). An init container waits for PostgreSQL and writes a `pg_dump` in custom
format to a shared `emptyDir`; then a curl container uploads it, named after the time
it was taken, to `BACKUP_UPLOAD_URL`, and pings `BACKUP_HEARTBEAT_URL` if set. In
production that URL can only add files to the bucket: see
[`infra/README.md`](../infra/README.md) for how backups are protected and restored.

**Network policies.** Everything entering a pod in the namespace is denied unless
allowed:

- the monitor accepts traffic only from the ingress controller (namespace
  `kube-system` on k3s);
- PostgreSQL accepts traffic only from the monitor and the backup job, and cannot open
  any connection itself;
- in production, cert-manager's solver pods accept traffic from the ingress controller.

A new pod's policies take a second or two to apply, and until then its connections
are refused. That is why both the monitor's init container and the backup job wait
for PostgreSQL in a loop instead of trying once.

The monitor's outgoing traffic is not restricted: it has to reach the services it
checks, the email provider and the heartbeat URL.

## Security settings

- The namespace enforces the `restricted` Pod Security Standard: Kubernetes rejects
  any pod in it that runs as root, can gain privileges or keeps Linux capabilities.
- Every container runs as a fixed non-root user (the monitor as 10001, PostgreSQL as
  70), with all capabilities dropped, the default seccomp profile and a read-only root
  filesystem. The places that must be writable are small `emptyDir` volumes (`/tmp`,
  PostgreSQL's socket directory) and the database volume.
- No service account token is mounted in the monitor: it never talks to the
  Kubernetes API.
- Passwords live only in the Secret; the ConfigMap holds the rest.

## How it was checked

On a local k3s cluster (v1.37) with both amd64 and arm64 images:

- the local overlay applies without Pod Security warnings and a root pod in the
  namespace is rejected;
- the page and the API answer through Traefik;
- inside the containers: the right user, no capabilities, read-only root, no token;
- the network policies: the monitor is unreachable from other namespaces and pods,
  PostgreSQL only from the monitor, and PostgreSQL cannot connect out;
- stopping PostgreSQL makes the monitor not ready without restarting it (the page
  answers 503) and starting it again brings everything back, with the stored results
  still there.

Week 5 added, on the same cluster with the local overlay plus the backup component and
the redirect:

- plain HTTP is redirected to HTTPS, and HTTPS serves the page with the
  `Strict-Transport-Security` header;
- a backup job uploads the dump to a stand-in for the write-only URL;
- restoring that dump brings back data deleted after the backup.

cert-manager and Let's Encrypt need a real domain, so they are first checked on the
real deployment.

CI renders both overlays and validates them, and `cluster/`, against the Kubernetes
schemas (and those of cert-manager, Traefik and k3s) with kubeconform on every run.

## Limits

- **One node.** If the machine goes down, so does everything on it; the backups are
  what survives. More nodes and a managed database would remove that, at a cost this
  project does not justify.
- **Deploys are by hand** (`kubectl apply`). Automating them (a CI job with cluster
  access, or a GitOps tool such as Argo CD or Flux in the cluster) is the next step.
