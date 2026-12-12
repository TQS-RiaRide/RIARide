#!/usr/bin/env bash
# Creates synthetic users in the local Keycloak (infra/compose.yaml) and a dev-only client
# that allows the password grant, so tokens can be fetched with curl. Never run against
# staging or production. Idempotent: existing users and clients are left as they are.
#
# Usage, from the repository root, after `docker compose -f infra/compose.yaml up -d`:
#   infra/keycloak/create-dev-users.sh
set -euo pipefail

INFRA_DIR="$(cd "$(dirname "$0")/.." && pwd)"
ENV_FILE="$INFRA_DIR/.env"
DEV_CLIENT=riaride-dev-cli

if [[ ! -f "$ENV_FILE" ]]; then
  echo "Missing $ENV_FILE: copy infra/.env.example and set the passwords." >&2
  exit 1
fi
set -a
# shellcheck source=/dev/null
source "$ENV_FILE"
set +a
: "${DEV_USER_PASSWORD:?set DEV_USER_PASSWORD in infra/.env}"

# Only the local stack: refuse a Docker daemon reached over the network (DOCKER_HOST or a
# remote context), so the script cannot create these users and client on a shared server.
docker_endpoint="${DOCKER_HOST:-$(docker context inspect --format '{{.Endpoints.docker.Host}}' 2>/dev/null || true)}"
case "$docker_endpoint" in
  unix://* | npipe://* | "") ;;
  *)
    echo "Refusing to run: Docker endpoint '$docker_endpoint' is not local. This script is for the local stack only." >&2
    exit 1
    ;;
esac

compose_cmd() {
  docker compose -f "$INFRA_DIR/compose.yaml" "$@"
}
KC_SERVER=http://localhost:8080
# shellcheck source=infra/keycloak/users-lib.sh
source "$INFRA_DIR/keycloak/users-lib.sh"

echo "Waiting for Keycloak..."
wait_for_keycloak
kcadm get "realms/$REALM" --fields realm >/dev/null

# Dev-only public client with the password grant and the same token mappers as the SPA.
if [[ -z "$(kcadm get clients -r "$REALM" -q clientId="$DEV_CLIENT" --fields id --format csv --noquotes)" ]]; then
  kcadm create clients -r "$REALM" -f - <<JSON >/dev/null
{
  "clientId": "$DEV_CLIENT",
  "publicClient": true,
  "standardFlowEnabled": false,
  "directAccessGrantsEnabled": true,
  "protocolMappers": [{
    "name": "hotel_id",
    "protocol": "openid-connect",
    "protocolMapper": "oidc-usermodel-attribute-mapper",
    "config": {
      "user.attribute": "hotel_id",
      "claim.name": "hotel_id",
      "jsonType.label": "String",
      "access.token.claim": "true",
      "id.token.claim": "true"
    }
  }]
}
JSON
  echo "Created client $DEV_CLIENT"
fi

# newcomer.rodaleve starts with no role: the admin gives them one in the E2E test of RIA-113.
for entry in "${DEMO_USERS[@]}" "newcomer.rodaleve;Bruno;Costa;;"; do
  create_user_if_missing "$entry" "$DEV_USER_PASSWORD"
done

link_demo_data

cat <<EOF2

Done. Get a token, for example:
  curl -s -d grant_type=password -d client_id=$DEV_CLIENT -d username=manager.praia \\
    --data-urlencode "password=\$DEV_USER_PASSWORD" \\
    http://localhost:8180/realms/$REALM/protocol/openid-connect/token
EOF2
