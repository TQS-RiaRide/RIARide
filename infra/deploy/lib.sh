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
# Monitoring (Prometheus, Loki, Alloy, Grafana; RIA-1684) runs in an environment whose variable
# MONITORING_ENABLED is "true", and then needs the Grafana admin password. The VM's memory is tight
# (two stacks in 3.7 GB), so each environment chooses.
MONITORING_SETTINGS=(
  GRAFANA_ADMIN_PASSWORD
)
# The demo staff accounts (create-demo-users.sh): all required in staging. In production each is
# optional, so a privileged account exists only where the team chose to set its password.
STAGING_SETTINGS=(
  DEMO_ADMIN_PASSWORD
  DEMO_OPERATOR_PASSWORD
  DEMO_TECHNICIAN_PASSWORD
  DEMO_MANAGER_PASSWORD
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

# True when this environment runs the monitoring profile.
monitoring_enabled() {
  [[ "${MONITORING_ENABLED:-}" == true ]]
}

# Sets ENV_NAME, ENV_DIR and TLS_DIR, and fails if a required setting is missing.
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
  export TLS_DIR="${TLS_DIR:-$ENV_DIR/tls}"
  if [[ ! -f "$TLS_DIR/cert.pem" || ! -f "$TLS_DIR/key.pem" ]]; then
    echo "Missing $TLS_DIR/cert.pem or key.pem: run infra/deploy/bootstrap-vm.sh on the VM." >&2
    exit 1
  fi
  local name missing=() required=("${REQUIRED_SETTINGS[@]}")
  if [[ "$ENV_NAME" == staging ]]; then
    required+=("${STAGING_SETTINGS[@]}")
  fi
  if monitoring_enabled; then
    required+=("${MONITORING_SETTINGS[@]}")
  fi
  for name in "${required[@]}"; do
    [[ -n "${!name:-}" ]] || missing+=("$name")
  done
  if ((${#missing[@]} > 0)); then
    echo "Missing settings for $ENV_NAME: ${missing[*]} (GitHub environment secrets and variables)." >&2
    exit 1
  fi
  check_demo_passwords_differ
}

# Docker Compose on the environment's stack, with the deploy override and every profile
# (monitoring only where MONITORING_ENABLED is true).
# --env-file /dev/null: only the process environment counts, never a stray infra/.env.
# Alloy reads the containers' logs of this project through the rootless Docker socket.
stack() {
  local profiles=(--profile app --profile sim) socket="${DOCKER_HOST:-unix:///run/user/$(id -u)/docker.sock}"
  if monitoring_enabled; then
    profiles+=(--profile monitoring)
  fi
  COMPOSE_PROJECT="riaride-$ENV_NAME" DOCKER_SOCKET="${socket#unix://}" \
    docker compose -p "riaride-$ENV_NAME" --env-file /dev/null \
    -f "$INFRA_DIR/compose.yaml" -f "$INFRA_DIR/compose.deploy.yaml" \
    "${profiles[@]}" "$@"
}
