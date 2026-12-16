# Kubernetes

Manifests to run the monitor and its PostgreSQL database on a single-node
[k3s](https://k3s.io) cluster, written with Kustomize: a `base` with everything shared
and one overlay per place it runs.

```
k8s/
├── base/
│   ├── namespace.yaml          namespace with the "restricted" Pod Security level
│   ├── monitor.yaml            Deployment + Service of the monitor
│   ├── postgres.yaml           StatefulSet + headless Service of PostgreSQL
│   ├── ingress.yaml            Ingress for the status page (Traefik)
│   └── network-policies.yaml   who may talk to whom
└── overlays/
    ├── local/                  your own machine: local image, test passwords
    └── production/             the real deployment: image from GHCR, real secrets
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

1. **Secrets.** Copy `overlays/production/secrets.env.example` to `secrets.env` in the
   same folder and fill it in. The file is ignored by git; Kustomize turns it into a
   Secret when you apply.
2. **Image.** Set `newTag` in `overlays/production/kustomization.yaml` to the commit
   you want to deploy: CI tags every image pushed from `main` with its commit SHA.
   Rolling back is putting the previous SHA back.
3. **Pulling the image.** While the package on GHCR is private the cluster needs
   credentials: create a `docker-registry` Secret with a token that can read packages
   and add it as `imagePullSecrets` to the Deployment. Once the package is public
   nothing is needed.
4. **DNS.** Point the host in the Ingress (`estado.ouscouting.com`) at the node.
5. **Apply.** `kubectl apply -k k8s/overlays/production`.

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
monitor's Service. TLS is not set up yet.

**Network policies.** Everything entering a pod in the namespace is denied unless
allowed:

- the monitor accepts traffic only from the ingress controller (namespace
  `kube-system` on k3s);
- PostgreSQL accepts traffic only from the monitor, and cannot open any connection
  itself.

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

CI renders both overlays and validates them against the Kubernetes schemas with
kubeconform on every run.

## Not done yet

- **TLS** for the status page (week 5, with Let's Encrypt).
- **Backups** of the database: today the data is on one disk only.
- **The cluster itself**: a k3s node on an Oracle Cloud ARM virtual machine, created
  with Terraform (week 5).
