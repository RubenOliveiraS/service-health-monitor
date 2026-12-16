# Infrastructure

Terraform for the machine the monitor runs on: one ARM virtual machine in Oracle Cloud
(within the Always Free tier), with k3s installed on its first boot, and a private
bucket for the database backups.

```
infra/oci/
├── versions.tf                 Terraform and provider versions, OCI credentials
├── variables.tf                inputs, with checks (SSH not open to everyone, free-tier sizes…)
├── main.tf                     compartment and policy location
├── network.tf                  virtual network, subnet, internet gateway, firewall
├── compute.tf                  the A1 machine (Ubuntu 24.04, ARM)
├── cloud-init.yaml.tftpl       first boot: firewall, k3s settings, cert-manager, k3s
├── open-firewall-for-k3s.sh    lets k3s traffic through Oracle's image firewall
├── backups.tf                  bucket, retention, write-only upload URL
├── outputs.tf                  public IP, SSH commands, backup URL
├── terraform.tfvars.example    the values you fill in
└── tests/plan.tftest.hcl       checks of the plan with mocked providers
```

## What it creates

| Piece | Details |
|---|---|
| Network | A VCN with one public subnet. The firewall (security list) lets in SSH only from your address and HTTP/HTTPS from anywhere. The Kubernetes API is not public: you reach it through an SSH tunnel. The VCN's default security list, which opens SSH to everyone, is emptied. |
| Machine | `VM.Standard.A1.Flex` (Ampere, ARM), 2 cores and 12 GB by default, Ubuntu 24.04, 50 GB disk. Only version 2 of the metadata service. |
| First boot | Opens Oracle's image firewall for k3s, installs a pinned k3s release with Secrets encrypted at rest, and leaves cert-manager in k3s's auto-deploy folder. |
| Backups | A private bucket. Each backup is locked for 30 days (it cannot be overwritten or deleted) and deleted by Object Storage the day after. The cluster gets a write-only URL that expires in a year. |

Always Free covers 4 Ampere cores and 24 GB of memory in total, 200 GB of block storage
and 10 GB of standard Object Storage per tenancy, in your home region only (see Oracle's
[Always Free resources](https://docs.oracle.com/iaas/Content/FreeTier/resourceref.htm)).
The defaults stay well inside that; the variables refuse sizes beyond it.

## Deploying it, step by step

### 1. Prerequisites

- An Oracle Cloud account. Your **home region** is chosen when you sign up and cannot
  be changed; Always Free resources only exist there.
- [Terraform](https://developer.hashicorp.com/terraform/install) 1.10 or newer,
  `kubectl`, and an SSH key (`ssh-keygen -t ed25519` if you have none).
- **An API key for Terraform.** In the console: your profile → *API keys* → *Add API
  key* → *Generate API key pair*. Download the private key, then copy the configuration
  preview it shows into `~/.oci/config` and set `key_file` to where you saved the key.
  Terraform reads its credentials from that file; they never go in this repository.

### 2. Create the machine

```bash
cd infra/oci
cp terraform.tfvars.example terraform.tfvars   # fill in: tenancy, region, SSH key, your IP
terraform init
terraform plan        # read what it will create
terraform apply
```

If Oracle answers *Out of host capacity*, the region has no free ARM machines at the
moment: try another `availability_domain_number`, or again later.

`admin_cidr` is your public IP with `/32`. If it changes (home connections often do),
update it and run `terraform apply` again: only the firewall rule changes.

### 3. Wait for k3s and connect `kubectl`

```bash
ssh ubuntu@$(terraform output -raw public_ip) cloud-init status --wait   # a few minutes

# The cluster's credentials (admin access: keep the file private).
ssh ubuntu@$(terraform output -raw public_ip) sudo cat /etc/rancher/k3s/k3s.yaml > ~/.kube/health-monitor.yaml
chmod 600 ~/.kube/health-monitor.yaml

# In another terminal, keep the tunnel open while you use kubectl.
$(terraform output -raw kubernetes_api_tunnel)

export KUBECONFIG=~/.kube/health-monitor.yaml
kubectl get nodes
kubectl -n cert-manager get pods      # three pods Running before you continue
```

The file points at `https://127.0.0.1:6443`, which is the tunnel's end.

### 4. DNS

Create an `A` record for the status page's host (`estado.ouscouting.com` in
`k8s/overlays/production`) pointing at `terraform output -raw public_ip`. Let's Encrypt
can only issue the certificate once the name resolves to the machine.

### 5. The image

The cluster pulls `ghcr.io/rubenoliveiras/service-health-monitor`. CI publishes it,
for amd64 and arm64, on every push to `main` once the repository is public. Until then,
build and push it yourself:

```bash
docker login ghcr.io                     # a token with write:packages
docker buildx build --platform linux/arm64 \
  -t ghcr.io/rubenoliveiras/service-health-monitor:$(git rev-parse --short HEAD) --push .
```

A package pushed from a private repository is private too: make it public in the
package's settings on GitHub, or give the cluster a pull secret (see
[`k8s/README.md`](../k8s/README.md)). Then set `newTag` in
`k8s/overlays/production/kustomization.yaml` to that tag.

### 6. Deploy the monitor

```bash
cd k8s/overlays/production
cp secrets.env.example secrets.env       # database and admin passwords, alerts
cp backup.env.example backup.env
terraform -chdir=../../../infra/oci output -raw backup_upload_url   # → BACKUP_UPLOAD_URL
cd ../../..
kubectl apply -k k8s/overlays/production
kubectl -n health-monitor get pods,certificate
```

The certificate shows `READY True` within a minute or two; then open the page over
HTTPS. Plain HTTP is redirected.

If it stays `False`, `kubectl -n health-monitor describe challenge` says why. The usual
causes are a DNS record that does not point at the machine yet, or port 80 not reaching
it (security list, image firewall).

### 7. Check a backup

```bash
kubectl -n health-monitor create job --from=cronjob/postgres-backup backup-test
kubectl -n health-monitor logs -f job/backup-test -c upload    # "Uploaded monitor-….dump"
```

The file appears in the bucket (Storage → Buckets → `health-monitor-backups`). After
that, the CronJob runs every night at 03:17 (Madrid time).

## Restoring a backup

The cluster can only write backups, not read them, so you download one yourself: from
the bucket in the console, or with `oci os object get`. Then:

```bash
kubectl -n health-monitor scale deployment monitor --replicas=0     # no writes meanwhile
kubectl -n health-monitor exec -i postgres-0 -- \
  pg_restore --clean --if-exists --no-owner -U monitor -d monitor < monitor-20261216T031700Z.dump
kubectl -n health-monitor scale deployment monitor --replicas=1
```

This procedure was tested on a local cluster: data deleted after a backup came back.

## Day-to-day

- **Updates of Ubuntu** are installed automatically (security updates, Ubuntu's
  default). A kernel update needs a reboot: `ssh … sudo reboot`; k3s and the monitor
  come back by themselves.
- **Upgrading k3s**: on the machine, run the installer of the new release with
  `INSTALL_K3S_VERSION=…`. Changing `k3s_version` in Terraform only affects a new
  machine.
- **The backup URL expires** a year after it was created
  (`terraform output backup_upload_url_expires`). To renew it:
  `terraform apply -replace=time_offset.backup_upload_url_expiry`, then put the new URL
  in `backup.env` and apply the overlay again.
- **Replacing the machine** (`terraform apply -replace=oci_core_instance.k3s`) loses
  everything on its disk, the database included: restore the last backup afterwards.

## Removing everything

`terraform destroy` removes it all except the bucket while it holds locked backups. To
remove the bucket too, delete its retention rule in the console, delete the backups,
and run `terraform destroy` again.

## Tests

```bash
terraform test
```

They check the plan with mocked providers, so they need no account: the machine stays
within Always Free, only SSH (from your address), HTTP and HTTPS come in, the first
boot installs the pinned k3s with encrypted Secrets and cert-manager, the backup bucket
is private and its URL write-only, and unsafe values (SSH open to everyone, too many
cores) are refused.
