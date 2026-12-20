#!/usr/bin/env bash
# Shared by deploy.sh, configure-realm.sh and create-demo-users.sh: resolves an environment (staging or production)
# and runs Docker Compose on its stack. Sourced, not executed.
#
# Settings come from the process environment, not from a file on the VM: the Deploy workflow
# maps the GitHub environment's secrets and variables into the job (infra/deploy/README.md).

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
INFRA_DIR="$(cd "$DEPLOY_DIR/.." && pwd)"
# Host-only directory with each environment's tls/ (created by bootstrap-vm.sh).
RIARIDE_ROOT="${RIARIDE_ROOT:-/srv/riaride}"
MONITORING_PROJECT=riaride-monitoring
MONITORING_TARGETS_DIR="$RIARIDE_ROOT/monitoring/targets"
MONITORING_VOLUMES=(riaride-staging_prometheus-data riaride-staging_grafana-data riaride-staging_loki-data)
# shellcheck disable=SC2034 # used by deploy.sh, which sources this file
MONITORING_SERVICES=(prometheus loki alloy docker-socket-proxy grafana)
REQUIRED_SETTINGS=(
  PUBLIC_URL
  HTTPS_PORT
  POSTGRES_PASSWORD
  KEYCLOAK_DB_PASSWORD
  KEYCLOAK_ADMIN_PASSWORD
  KEYCLOAK_BACKEND_CLIENT_SECRET
  STRIPE_SECRET_KEY
  DEMO_GUEST_PASSWORD
)
# The demo staff accounts (create-demo-users.sh): all required in staging. In production each is
# optional, so a privileged account exists only where the team chose to set its password.
STAGING_SETTINGS=(
  GRAFANA_ADMIN_PASSWORD
  DEMO_ADMIN_PASSWORD
  DEMO_OPERATOR_PASSWORD
  DEMO_TECHNICIAN_PASSWORD
  DEMO_MANAGER_PASSWORD
)
# The SLO alerts' email (RIA-143): required wherever monitoring runs. Kept apart from
# STAGING_SETTINGS, whose values must all differ: the sender may well be one of the recipients.
ALERT_SETTINGS=(
  SMTP_HOST
  SMTP_USER
  SMTP_PASSWORD
  SMTP_FROM
  ALERT_EMAIL_TO
)

# Fails when two roles' demo passwords are equal, which would give one role's holder the other's
# access. Compared in the shell only, so no password reaches a process argument or the output.
check_demo_passwords_differ() {
  local settings=("${STAGING_SETTINGS[@]}" DEMO_GUEST_PASSWORD) first second
  for first in "${settings[@]}"; do
    for second in "${settings[@]}"; do
      if [[ "$first" < "$second" && -n "${!first:-}" && "${!first:-}" == "${!second:-}" ]]; then
        echo "$first and $second must differ." >&2
        exit 1
      fi
    done
  done
}

# Sets ENV_NAME, ENV_DIR, TLS_DIR, COMPOSE_PROJECT, MONITORING_ENABLED and DOCKER_SOCKET, and fails if a
# required setting is missing.
load_environment() {
  ENV_NAME="$1"
  case "$ENV_NAME" in
    staging | production) ;;
    *)
      echo "Unknown environment '$ENV_NAME': use staging or production." >&2
      exit 2
      ;;
  esac
  ENV_DIR="$RIARIDE_ROOT/$ENV_NAME"
  export COMPOSE_PROJECT="riaride-$ENV_NAME"
  # The one monitoring stack (RIA-175, ADR 0015, compose.monitoring.yaml) watches both
  # environments and is deployed with staging, whose GitHub environment holds its secrets (Grafana's
  # password and the alert email). Production's deploy only joins its backend and proxy to the
  # shared network.
  MONITORING_ENABLED=false
  [[ "$ENV_NAME" == staging ]] && MONITORING_ENABLED=true
  if [[ "${DOCKER_HOST:-}" == unix://* ]]; then
    export DOCKER_SOCKET="${DOCKER_HOST#unix://}"
  elif [[ "$MONITORING_ENABLED" == true ]]; then
    echo "DOCKER_HOST must be a unix:// URL (the rootless Docker's socket): Alloy needs it to collect logs." >&2
    exit 1
  fi
  export TLS_DIR="${TLS_DIR:-$ENV_DIR/tls}"
  if [[ ! -f "$TLS_DIR/cert.pem" || ! -f "$TLS_DIR/key.pem" ]]; then
    echo "Missing $TLS_DIR/cert.pem or key.pem: run infra/deploy/bootstrap-vm.sh on the VM." >&2
    exit 1
  fi
  local name missing=() required=("${REQUIRED_SETTINGS[@]}")
  if [[ "$ENV_NAME" == staging ]]; then
    required+=("${STAGING_SETTINGS[@]}")
  fi
  if [[ "$MONITORING_ENABLED" == true ]]; then
    required+=("${ALERT_SETTINGS[@]}")
  fi
  for name in "${required[@]}"; do
    [[ -n "${!name:-}" ]] || missing+=("$name")
  done
  if ((${#missing[@]} > 0)); then
    echo "Missing settings for $ENV_NAME: ${missing[*]} (GitHub environment secrets and variables)." >&2
    exit 1
  fi
  check_demo_passwords_differ
  ensure_monitoring_networks
  ensure_monitoring_targets_dir
}

# Host directory holding one file_sd JSON file per deployed environment so Prometheus only scrapes
# environments that are currently deployed (prevents SLO4 from firing for a never-deployed or
# stopped stack).
ensure_monitoring_targets_dir() {
  mkdir -p "$MONITORING_TARGETS_DIR"
}

# Registers an environment as a Prometheus file_sd target once its stack is healthy. Written to a
# temporary file and moved into place so Prometheus never reads a partial JSON file.
register_monitoring_target() {
  local env_name="$1"
  local target_file="$MONITORING_TARGETS_DIR/$env_name.json"
  local tmp_file="$target_file.tmp"
  ensure_monitoring_targets_dir
  printf '[{"targets":["riaride-%s-backend:9081"],"labels":{"environment":"%s"}}]\n' \
    "$env_name" "$env_name" >"$tmp_file"
  chmod 644 "$tmp_file"
  mv "$tmp_file" "$target_file"
}

# One network per environment, shared by that environment's backend and edge proxy and the monitoring
# stack, so Prometheus reaches both backends and the proxies reach Grafana without a staging container
# ever sharing a network with a production one. Compose files name them as external, so both must
# exist before any stack starts (the monitoring stack joins both). Compose never deletes them.
ensure_monitoring_networks() {
  local network
  for network in riaride-staging-monitoring riaride-production-monitoring; do
    docker network inspect "$network" >/dev/null 2>&1 || docker network create "$network" >/dev/null
  done
}

# The monitoring stack's data lives in the volumes the per-stack monitoring created in staging
# (compose.monitoring.yaml names them), so Grafana keeps its account and history. Created here only
# on a VM that never had them, because Compose does not create external volumes.
ensure_monitoring_volumes() {
  local volume
  for volume in "${MONITORING_VOLUMES[@]}"; do
    docker volume inspect "$volume" >/dev/null 2>&1 || docker volume create "$volume" >/dev/null
  done
}

# Docker Compose on the environment's stack, with the deploy override and its profiles.
# --env-file /dev/null: only the process environment counts, never a stray infra/.env.
stack() {
  docker compose -p "$COMPOSE_PROJECT" --env-file /dev/null \
    -f "$INFRA_DIR/compose.yaml" -f "$INFRA_DIR/compose.deploy.yaml" \
    --profile app --profile sim "$@"
}

# Docker Compose on the shared monitoring stack (its own project), whose services are named on
# the command line of `up`. Alloy collects the logs of both stacks, through the Docker daemon's
# socket: the rootless daemon's, which DOCKER_HOST names, not /var/run/docker.sock.
monitoring_stack() {
  docker compose -p "$MONITORING_PROJECT" --env-file /dev/null \
    -f "$INFRA_DIR/compose.yaml" -f "$INFRA_DIR/compose.monitoring.yaml" \
    --profile monitoring "$@"
}

# Removes the monitoring containers this stack's own project still has, from before the monitoring
# stack was shared: otherwise two Grafanas would use the same data volume (--remove-orphans leaves
# services of an inactive profile alone). Volumes stay: the shared stack reuses them.
remove_monitoring() {
  docker compose -p "$COMPOSE_PROJECT" --env-file /dev/null \
    -f "$INFRA_DIR/compose.yaml" -f "$INFRA_DIR/compose.deploy.yaml" \
    --profile monitoring rm -sf grafana alloy prometheus loki docker-socket-proxy >/dev/null
}
