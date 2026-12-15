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
  # Monitoring (RIA-175, ADR 0015) runs in staging only until its memory is measured there:
  # staging and production share a 3.7 GB VM, and the containers add up to about 1.1 GB per stack.
  # To enable it in production, make this true for production after recording the numbers.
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
}

# Docker Compose on the environment's stack, with the deploy override and its profiles (monitoring
# only where MONITORING_ENABLED).
# Alloy collects the logs of this project's containers, through the Docker daemon's socket: the
# rootless daemon's, which DOCKER_HOST names, not /var/run/docker.sock.
# --env-file /dev/null: only the process environment counts, never a stray infra/.env.
stack() {
  local profiles=(--profile app --profile sim)
  if [[ "$MONITORING_ENABLED" == true ]]; then
    profiles+=(--profile monitoring)
  fi
  docker compose -p "$COMPOSE_PROJECT" --env-file /dev/null \
    -f "$INFRA_DIR/compose.yaml" -f "$INFRA_DIR/compose.deploy.yaml" \
    "${profiles[@]}" "$@"
}

# Removes the monitoring containers of this project where monitoring is off, so a stack that had it
# does not keep Grafana reachable (--remove-orphans leaves services of an inactive profile alone).
remove_monitoring() {
  docker compose -p "$COMPOSE_PROJECT" --env-file /dev/null \
    -f "$INFRA_DIR/compose.yaml" -f "$INFRA_DIR/compose.deploy.yaml" \
    --profile monitoring rm -sf -v grafana alloy prometheus loki docker-socket-proxy >/dev/null
}
