# Deployment to the university VM

Staging and production run as two Docker Compose stacks on one university VM ([ADR 0011](../../docs/architecture/adr/0011-deployment.md), QA Manual 4.2). The VM accepts SSH only from the university network (eduroam or VPN), so GitHub cannot connect to it. Instead, a self-hosted GitHub Actions runner on the VM polls GitHub and runs the jobs that touch the stacks.

| Environment | Address | Compose project | Deployed by |
|---|---|---|---|
| Staging | `https://<vm-hostname>:8443` | `riaride-staging` | Every commit on `main` whose CI passed, automatically |
| Production | `https://<vm-hostname>` | `riaride-production` | A release tag (`iter*`, `final_v*`, `v*`) on a commit of `main`, after approval |

## Workflows

| Workflow | Trigger | Runs on | What it does |
|---|---|---|---|
| [`publish.yml`](../../.github/workflows/publish.yml) | `CI` passed on a push to `main`; "Run workflow" on `main` | GitHub-hosted, then the VM | Builds the backend, frontend (with `VITE_KEYCLOAK_URL=/auth`), simulator and Keycloak (with the login theme) images, scans them with Trivy (fails on HIGH or CRITICAL with a fix), pushes `ghcr.io/tqs-riaride/riaride-<service>:sha-<commit>`, then deploys them to staging |
| [`release.yml`](../../.github/workflows/release.yml) | Tag `iter*`, `final_v*` or `v*` | GitHub-hosted, then the VM | Checks the tag is on `main` and its `sha-<commit>` images exist, adds the tag to them (nothing is rebuilt), then deploys them to production after approval |
| [`deploy.yml`](../../.github/workflows/deploy.yml) | Called by the two above; "Run workflow" (environment, image tag) | VM | Pulls the images, recreates the stack, waits for every health check, runs [`configure-realm.sh`](configure-realm.sh) and [`create-demo-users.sh`](create-demo-users.sh), checks `/api/v1/health` and `/auth/realms/riaride` through the edge proxy, removes unused images. Run by hand to redeploy or roll back |
| [`logs.yml`](../../.github/workflows/logs.yml) | "Run workflow" (environment, lines) | VM | Prints each container's recent logs. The repository is public, so the logs are too |
| [`clean.yml`](../../.github/workflows/clean.yml) | "Run workflow" (environment, confirmation, keep data) | VM | `docker compose down`, optionally with the volumes. Production needs approval |

Build and scan run on GitHub-hosted runners, so the VM never holds a token that can write packages.

## Settings: GitHub environments

Nothing secret is stored on the VM or in the repository. Each GitHub environment (*repository Settings → Environments*) holds its own values under the same names, and [`deploy.yml`](../../.github/workflows/deploy.yml) maps them into the job, where [`deploy.sh`](deploy.sh) and Compose read them.

| Name | Kind | Staging | Production |
|---|---|---|---|
| `PUBLIC_URL` | variable | `https://<vm-hostname>:8443` | `https://<vm-hostname>` |
| `HTTPS_PORT` | variable | `8443` | `443` |
| `POSTGRES_PASSWORD` | secret | `openssl rand -hex 24` | another one |
| `KEYCLOAK_DB_PASSWORD` | secret | `openssl rand -hex 24` | another one |
| `KEYCLOAK_ADMIN_PASSWORD` | secret | `openssl rand -hex 24` | another one |
| `KEYCLOAK_BACKEND_CLIENT_SECRET` | secret | `openssl rand -hex 24` | another one |
| `STRIPE_SECRET_KEY` | secret | Stripe **test mode** key (`sk_test_...`) | same or another test key |
| `GRAFANA_ADMIN_PASSWORD` | secret | admin login of Grafana at `<PUBLIC_URL>/grafana/`, for example `openssl rand -base64 18` | not used: the one monitoring stack is deployed with staging |
| `SMTP_HOST` | secret | SMTP server of the SLO alert emails, `host:port` (RIA-143) | not used: the one monitoring stack is deployed with staging |
| `SMTP_USER` | secret | its account | not used |
| `SMTP_PASSWORD` | secret | its password (an app password where the provider has them) | not used |
| `SMTP_FROM` | secret | sender address of the alerts | not used |
| `ALERT_EMAIL_TO` | secret | the team's addresses, separated by `;` (personal data: never in the repository) | not used |
| `DEMO_GUEST_PASSWORD` | secret | password of `guest.demo`, for example `openssl rand -base64 18` | another one |
| `DEMO_ADMIN_PASSWORD` | secret | password of `admin.riaride` | another one, optional |
| `DEMO_OPERATOR_PASSWORD` | secret | password of `operator.rodaleve` | another one, optional |
| `DEMO_TECHNICIAN_PASSWORD` | secret | password of `technician.rodaleve` | another one, optional |
| `DEMO_MANAGER_PASSWORD` | secret | password of the three `manager.*` | another one, optional |
| `LOADTEST_GUEST_PASSWORD` | secret | password of the load test's `loadtest.001` to `loadtest.050`, for example `openssl rand -base64 18` | not set (the load test runs against staging only) |

PostgreSQL keeps the passwords it was first started with. To change `POSTGRES_PASSWORD` or `KEYCLOAK_DB_PASSWORD` later, run Clean without keeping the data, then redeploy.

Environment protection rules, required because the repository is public:

- `staging`: deployment branches limited to `main`.
- `production`: deployment branches and tags `main`, `iter*`, `final_v*` and `v*` (`main` for a rollback with "Run workflow"); required reviewers (at least one member other than the author of the release); no self-review.

## Stack

[`compose.deploy.yaml`](../compose.deploy.yaml) applies on top of [`compose.yaml`](../compose.yaml), so the same services run locally and on the VM. Its changes:

- the backend, frontend, simulator, Keycloak and edge proxy run the GHCR images tagged `IMAGE_TAG`;
- only the edge proxy publishes a port. Its image is built from [`proxy/Dockerfile`](../proxy/Dockerfile), with [`proxy/nginx.conf`](../proxy/nginx.conf) baked in. It serves HTTPS and routes `/auth/` to Keycloak and the rest to the frontend, whose nginx forwards `/api/v1` to the backend;
- Keycloak runs in production mode under `/auth`, with `PUBLIC_URL` as its hostname;
- PostgreSQL, Keycloak, Mosquitto and the backend are reachable only on each stack's Compose network. Mosquitto still allows anonymous clients, which are only the backend and the simulator of the same stack.

The realm file allows redirects to `localhost` only and is imported only on the first start. On every deploy, `configure-realm.sh` points `riaride-spa` at `PUBLIC_URL` and sets the `riaride-backend` secret to `KEYCLOAK_BACKEND_CLIENT_SECRET`, so no generated secret has to be copied by hand.

Each environment's certificate is on the VM in `/srv/riaride/<env>/tls/`.

## Demo data and users

Both stacks run the backend with the `demo` profile ([`compose.deploy.yaml`](../compose.deploy.yaml)), so every deploy has the synthetic data of [`infra/README.md`](../README.md#demo-data): it is loaded once into the database, and later deploys, restarts and the daily refresh only add what is new (a month that has ended) and extend the demo stays. There are no real guests in either environment.

After `configure-realm.sh`, [`create-demo-users.sh`](create-demo-users.sh) creates these users and links the demo data to `guest.demo` and `technician.rodaleve`:

| User | Role | Password secret |
|---|---|---|
| `guest.demo` | Guest with an active stay pass and past trips | `DEMO_GUEST_PASSWORD` |
| `admin.riaride` | Admin | `DEMO_ADMIN_PASSWORD` |
| `operator.rodaleve` | Operator | `DEMO_OPERATOR_PASSWORD` |
| `technician.rodaleve` | Technician | `DEMO_TECHNICIAN_PASSWORD` |
| `manager.centro`, `manager.praia`, `manager.salinas` | Hotel manager of Marés Centro, Praia or Salinas | `DEMO_MANAGER_PASSWORD` |

Rules:

- **One secret per role, no two equal** (the deploy fails otherwise), so a password handed to someone opens that role only. The three managers are one role and share one.
- **Create-only.** A user that exists is never modified: not their password, not whether they are enabled, not their roles. An account an admin disabled or demoted stays so after a deploy. Changing a secret therefore changes nothing for an existing user: set the new password in Keycloak's admin console (*Users*), or delete the user there and run Deploy. A deleted user is created again by the next deploy; to keep an account out, disable it.
- **Production creates a staff account only while its secret is set**, so there is no privileged demo account unless the team asks for one. Removing the secret later does not remove the account. Staging requires every secret.
- Without the technician's account, the demo tickets stay unassigned to a real user until a deploy with its secret links them.

No client is added to the realm, so the dev-only password-grant client of the local stack does not exist here. Give each password privately to the people who need that role; never write one in the repository, a pull request or a workflow input.

If an environment already has hubs or bikes entered by hand, run Clean without keeping the data before the first deploy with the demo data: a hand-made hub or bike with the name or code of a demo one stops the backend from starting.

## One-time setup of the VM

Over SSH (eduroam or the university VPN), as a user with sudo, from a clone of this repository:

```sh
git clone https://github.com/TQS-RiaRide/RIARide.git && cd RIARide
sudo infra/deploy/bootstrap-vm.sh <vm-hostname>
```

[`bootstrap-vm.sh`](bootstrap-vm.sh) does the following, and skips any step that is already done:

- installs Docker Engine and the Compose plugin from Docker's apt repository;
- creates the user `riaride-deploy`, with no sudo, and runs **rootless Docker** for it. It also disables the root daemon, so neither the runner nor its jobs are root-equivalent;
- allows unprivileged ports from 443 (`net.ipv4.ip_unprivileged_port_start=443`);
- creates `/srv/riaride/{staging,production}/tls` with a self-signed certificate for the hostname. The edge proxy runs as the unprivileged `nginx` user, so on every run the script sets the directory to mode 750 and `key.pem` to mode 640, group-owned by the host gid that rootless Docker maps to the container's gid 101 (`/etc/subgid` start + 100). **Rerun the script on the VM once before deploying a proxy image that runs as `nginx`**, so the keys already there become readable;
- installs the GitHub Actions runner (checksum verified) as a service running as `riaride-deploy`, in the organization's runner group `riaride-deploy` (`RUNNER_GROUP`) with the label `riaride-deploy`;
- checks memory and outbound HTTPS to GitHub and GHCR.

The script asks for a runner registration token. Get it from the organization's *Settings → Actions → Runners → New runner*. It expires after an hour.

Then:

1. Create the environments `staging` and `production` with the values and protection rules above.
2. Make the organization settings below.
3. Merge to `main`, or run Publish on `main`.

Browsers show a warning for the self-signed certificate. To trust it, import `/srv/riaride/<env>/tls/cert.pem`. Ask the STIC whether ports 443 and 8443 of the VM are open to the university network.

## Organization settings (organization admin)

A self-hosted runner would run any workflow that reaches it, so these settings are required. They are not in the repository:

- **Runner group** `riaride-deploy` (*organization Settings → Actions → Runner groups*):
  - *Repository access*: selected repositories, only `RIARide`; *Allow public repositories* on, since the repository is public (the environments' rules and the workflow list below are what keep other code off the runner).
  - *Workflow access*: selected workflows, each as `TQS-RiaRide/RIARide/.github/workflows/<file>@<ref>`: `publish.yml`, `deploy.yml`, `logs.yml`, `clean.yml` and `load.yml` at `refs/heads/main`, and `release.yml` and `deploy.yml` at each release tag (`refs/tags/iter4`, `iter5`, `final_v1`, `v1.0.0`). References cannot be patterns: **add the next tag's two entries before pushing a tag** that is not listed.
- **Fork pull requests** (*Settings → Actions → General*): "Require approval for all external contributors".
- **Packages**: the first push creates `riaride-backend`, `riaride-frontend`, `riaride-simulator`, `riaride-keycloak` and `riaride-proxy` in the organization. The `org.opencontainers.image.source` label links each package to this repository, so the workflow's `GITHUB_TOKEN` can read them.

## Operations

Most tasks need no SSH: "Run workflow" on Deploy (redeploy or roll back to an image tag; tags published before the edge proxy became an image, `iter1` to `iter3`, have no `riaride-proxy` and cannot be deployed), Logs, Clean or Load. Load runs the k6 book-and-start load test against staging ([`load/README.md`](../../load/README.md)): it seeds the loadtest data on the VM with [`loadtest-data.sh`](loadtest-data.sh), runs k6, and always removes the data afterwards; it refuses production. On the VM, as `riaride-deploy` (`sudo -iu riaride-deploy`; set `DOCKER_HOST=unix:///run/user/$(id -u)/docker.sock` if the login shell does not):

| Task | Command |
|---|---|
| Status | `docker compose -p riaride-staging ps` |
| Follow logs | `docker compose -p riaride-staging logs -f backend` |
| Stop staging to free memory (the monitoring stack keeps running) | `rm -f /srv/riaride/monitoring/targets/staging.json && docker compose -p riaride-staging stop` |
| Runner status | `cd ~riaride-deploy/actions-runner && sudo ./svc.sh status` (as the sudo user) |
| Renew a certificate | Remove `/srv/riaride/<env>/tls/*.pem`, rerun `bootstrap-vm.sh`, then redeploy |

The VM (`deti-tqs-10.ua.pt`) has 3.7 GB of memory and 2 vCPUs. To fit both stacks, `compose.deploy.yaml` caps the JVM heaps (backend 384 MB, Keycloak 448 MB), `bootstrap-vm.sh` adds 4 GB of swap, and Release still stops staging (`stop-staging` in `release.yml`, which also removes `staging.json` so SLO4 does not alert) until the combined memory of staging, production and monitoring is measured. Check `docker stats --no-stream` on the VM and record it in the architecture's section 13 before removing `stop-staging`.

## Monitoring

One monitoring stack watches both environments (ADR 0015): Prometheus, Loki, Alloy and Grafana, as their own Compose project, `riaride-monitoring` ([`compose.monitoring.yaml`](../compose.monitoring.yaml)), with no published port. The staging deploy brings it up (`MONITORING_ENABLED` in `lib.sh`), because the secrets are the `staging` environment's; a production deploy only joins the production backend and edge proxy to the external Docker network `riaride-production-monitoring` (staging's go on `riaride-staging-monitoring`), which `lib.sh` creates. Only Prometheus and Grafana are on both networks, so no staging container shares a network with a production one; Prometheus has no login, so a staging container can read the production metrics, which hold no secrets. Prometheus uses `file_sd_configs` reading `/etc/prometheus/targets/*.json` (mounted from `/srv/riaride/monitoring/targets`, created and owned by the deploy user by `bootstrap-vm.sh` — **rerun `bootstrap-vm.sh` on the VM before deploying this change**). `deploy.sh` writes `<env>.json` once the stack is healthy, and `release.yml` (`stop-staging`) and `clean.yml` remove it, so a never-deployed or stopped environment emits no `up == 0` and does not trigger SLO4. Production has no target, and therefore no alerts, until its first release with this code. Alloy collects the logs of both stacks; every series and log stream carries an `environment` label, which the dashboards' `environment` variable and the SLO alerts use, so an alert names the environment it fires for. The stack keeps the data volumes the per-stack monitoring had in staging (`riaride-staging_grafana-data`, `riaride-staging_prometheus-data`, `riaride-staging_loki-data`, external volumes in the Compose file), so Grafana keeps its account and history; the first deploy after the change removes the old monitoring containers of `riaride-staging` (`remove_monitoring`) before the new ones start. Grafana has one root URL, the staging one: log in at `<STAGING PUBLIC_URL>/grafana/` (note that this address is down while staging is stopped after a release). The production proxy routes `/grafana/` to the same Grafana, but its login belongs at the staging address. Take it down with `docker compose -p riaride-monitoring down` (the external volumes keep their data even with `-v`; delete them explicitly with `docker volume rm` only if you want to wipe history); the Clean workflow's staging run does not touch it. Grafana is at `<PUBLIC_URL>/grafana/`, login `riaride-admin` with `GRAFANA_ADMIN_PASSWORD`, with the "RiaRide technical metrics" and "RiaRide deployment" dashboards. Alloy reads the logs of the stack's containers through the rootless Docker socket (`DOCKER_HOST`), and `deploy.sh` checks `/grafana/api/health` in its smoke test. Staging deploys fail until that secret and the five alert email secrets (`SMTP_*`, `ALERT_EMAIL_TO`) exist in the `staging` environment, and when `DOCKER_HOST` is not a `unix://` URL. Each deploy resets Grafana's password to the secret's value, so rotating it needs only a redeploy. Alloy has no access to the Docker socket: a `docker-socket-proxy` container holds it and answers only read requests for containers, and shares an internal network with Alloy alone (it can read every container's environment). Grafana's basic auth is off, so the password goes only through the rate-limited login form. The proxy limits login attempts to 5 a minute per address. Prometheus keeps 7 days of metrics and Loki 7 days of logs; the containers are capped at about 1.1 GB together, once for both environments, of which Grafana has 512 MB: under its first cap, 192 MB, it was killed for lack of memory while starting (RIA-143).

**Rolling back to a tag from before shared monitoring (RIA-175).** For staging, run `docker compose -p riaride-monitoring down` first: the older scripts start a second Grafana, Prometheus and Loki inside `riaride-staging` on the same data volumes. For production, remove `/srv/riaride/monitoring/targets/production.json` afterwards: the older production backend is not on `riaride-production-monitoring`, so SLO4 would alert for a healthy production until the file is removed.

**SLO alerts (RIA-143).** Grafana evaluates the alert rules on the four SLOs (QA Manual 4.3, [`slo-rules.yaml`](../monitoring/grafana/provisioning/alerting/slo-rules.yaml)) and emails them to `ALERT_EMAIL_TO` through `SMTP_HOST`, with the account `SMTP_USER` and `SMTP_PASSWORD` and the sender `SMTP_FROM`; all five are secrets of the `staging` environment, required by `lib.sh` wherever monitoring runs, and kept apart from the demo passwords, which must all differ, since the sender may be one of the recipients. To check the email after a deploy, open *Alerting → Contact points → riaride-team → Test* in Grafana. The firing alerts show under *Alerting → Alert rules*, folder *RiaRide SLOs*. To fire one on purpose, as the deploy user on the VM, stop the simulator (`docker stop riaride-staging-simulator-1`) until the email arrives, 3 to 4 minutes later: *SLO3: no telemetry reading for 2 minutes* fires. Start it again (`docker start riaride-staging-simulator-1`); the rule resolves within a minute and the resolved email can take up to 5 minutes more. A deploy recreates the backend and Keycloak: if the backend's health is not UP for over 2 minutes while they start (it counts Keycloak and MQTT), *SLO4* fires and then resolves, so expect that pair of emails during a slow deploy.
