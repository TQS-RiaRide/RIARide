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
  DEMO_USER_PASSWORD
)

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
  local name missing=()
  for name in "${REQUIRED_SETTINGS[@]}"; do
    [[ -n "${!name:-}" ]] || missing+=("$name")
  done
  if ((${#missing[@]} > 0)); then
    echo "Missing settings for $ENV_NAME: ${missing[*]} (GitHub environment secrets and variables)." >&2
    exit 1
  fi
}

# Docker Compose on the environment's stack, with the deploy override and every profile.
# --env-file /dev/null: only the process environment counts, never a stray infra/.env.
stack() {
  docker compose -p "riaride-$ENV_NAME" --env-file /dev/null \
    -f "$INFRA_DIR/compose.yaml" -f "$INFRA_DIR/compose.deploy.yaml" \
    --profile app --profile sim "$@"
}
