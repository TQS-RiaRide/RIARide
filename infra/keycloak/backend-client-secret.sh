#!/usr/bin/env bash
# Copies the secret Keycloak generated for the riaride-backend client on realm import into
# infra/.env (KEYCLOAK_BACKEND_CLIENT_SECRET), so the backend can call the Keycloak Admin API
# (guest sign-up, RIA-51; technicians, RIA-93), and gives that client the kc-admin-api scope that
# Keycloak 26.8.2 asks of it. Local stack and the end-to-end workflow only;
# staging and production take the secret from their GitHub environment (infra/deploy/README.md).
# The secret is never printed.
#
# Usage, from the repository root, after `docker compose -f infra/compose.yaml up -d`:
#   infra/keycloak/backend-client-secret.sh
#   docker compose -f infra/compose.yaml --profile app up -d backend   # picks the secret up
set -euo pipefail

INFRA_DIR="$(cd "$(dirname "$0")/.." && pwd)"
ENV_FILE="$INFRA_DIR/.env"
REALM=riaride
CLIENT=riaride-backend

if [[ ! -f "$ENV_FILE" ]]; then
  echo "Missing $ENV_FILE: copy infra/.env.example and set the passwords." >&2
  exit 1
fi

# Only the local stack, as in create-dev-users.sh.
docker_endpoint="${DOCKER_HOST:-$(docker context inspect --format '{{.Endpoints.docker.Host}}' 2>/dev/null || true)}"
case "$docker_endpoint" in
  unix://* | npipe://* | "") ;;
  *)
    echo "Refusing to run: Docker endpoint '$docker_endpoint' is not local." >&2
    exit 1
    ;;
esac

# shellcheck source=infra/keycloak/admin-api-scope-lib.sh
source "$INFRA_DIR/keycloak/admin-api-scope-lib.sh"

kcadm() {
  docker compose -f "$INFRA_DIR/compose.yaml" exec -T keycloak /opt/keycloak/bin/kcadm.sh "$@"
}

# The admin password reaches kcadm through KC_CLI_PASSWORD inside the container, never as an
# argument visible with ps.
kcadm_login() {
  docker compose -f "$INFRA_DIR/compose.yaml" exec -T keycloak sh -c \
    'KC_CLI_PASSWORD="$KC_BOOTSTRAP_ADMIN_PASSWORD" exec /opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master --user "$KC_BOOTSTRAP_ADMIN_USERNAME"'
}

echo "Waiting for Keycloak..."
logged_in=false
for _ in $(seq 1 60); do
  if kcadm_login >/dev/null 2>&1; then
    logged_in=true
    break
  fi
  sleep 2
done
if [[ "$logged_in" != true ]]; then
  echo "Could not log in to Keycloak as admin." >&2
  exit 1
fi

client_id="$(kcadm get clients -r "$REALM" -q clientId="$CLIENT" --fields id --format csv --noquotes | tr -d '\r')"
if [[ -z "$client_id" ]]; then
  echo "Client $CLIENT not found in realm $REALM." >&2
  exit 1
fi
secret="$(kcadm get "clients/$client_id/client-secret" -r "$REALM" --fields value --format csv --noquotes | tr -d '\r')"
if [[ -z "$secret" ]]; then
  echo "Client $CLIENT has no secret." >&2
  exit 1
fi

# Replaces the line, or appends it, without the secret ever reaching a command line.
umask 077
tmp="$(mktemp)"
trap 'rm -f "$tmp"' EXIT
grep -v '^KEYCLOAK_BACKEND_CLIENT_SECRET=' "$ENV_FILE" >"$tmp" || true
printf 'KEYCLOAK_BACKEND_CLIENT_SECRET=%s\n' "$secret" >>"$tmp"
cat "$tmp" >"$ENV_FILE"
grant_admin_api_scope "$client_id"
echo "KEYCLOAK_BACKEND_CLIENT_SECRET written to $ENV_FILE. Recreate the backend to use it."
