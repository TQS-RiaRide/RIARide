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
REALM=riaride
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

kcadm() {
  docker compose -f "$INFRA_DIR/compose.yaml" exec -T keycloak /opt/keycloak/bin/kcadm.sh "$@"
}

# Logs in with the admin credentials from the container's own environment (compose.yaml). The
# password reaches kcadm through KC_CLI_PASSWORD, never as a process argument (visible with ps):
# the single quotes keep the host's arguments to the variable names, expanded in the container.
kcadm_login() {
  docker compose -f "$INFRA_DIR/compose.yaml" exec -T keycloak sh -c \
    'KC_CLI_PASSWORD="$KC_BOOTSTRAP_ADMIN_PASSWORD" exec /opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master --user "$KC_BOOTSTRAP_ADMIN_USERNAME"'
}

json_escape() {
  local value=${1//\\/\\\\}
  printf '%s' "${value//\"/\\\"}"
}

echo "Waiting for Keycloak..."
for _ in $(seq 1 60); do
  if kcadm_login >/dev/null 2>&1; then
    break
  fi
  sleep 2
done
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

# username;first name;last name;realm role;hotel_id (empty when not a hotel manager)
USERS=(
  "manager.centro;Joana;Matos;HOTEL_MANAGER;00000000-0000-0000-0000-000000000001"
  "manager.praia;Rui;Pacheco;HOTEL_MANAGER;00000000-0000-0000-0000-000000000002"
  "manager.salinas;Marta;Cunha;HOTEL_MANAGER;00000000-0000-0000-0000-000000000003"
  "operator.rodaleve;Hugo;Simões;OPERATOR;"
  "technician.rodaleve;Sara;Lopes;TECHNICIAN;"
  "admin.riaride;Ana;Teixeira;ADMIN;"
  "guest.demo;Tomás;Ferreira;GUEST;"
)

for entry in "${USERS[@]}"; do
  IFS=';' read -r username first last role hotel <<<"$entry"
  if [[ -n "$(kcadm get users -r "$REALM" -q exact=true -q username="$username" --fields id --format csv --noquotes)" ]]; then
    echo "User $username exists, skipped"
    continue
  fi
  attributes="{}"
  if [[ -n "$hotel" ]]; then
    attributes="{\"hotel_id\": [\"$hotel\"]}"
  fi
  # The user, password included, goes through stdin, so the password never appears in a
  # process's arguments (visible with ps). Errors stay on stderr, so a failure shows its reason.
  kcadm create users -r "$REALM" -i -f - >/dev/null <<JSON
{
  "username": "$username",
  "enabled": true,
  "email": "$username@example.test",
  "emailVerified": true,
  "firstName": "$first",
  "lastName": "$last",
  "attributes": $attributes,
  "credentials": [{"type": "password", "value": "$(json_escape "$DEV_USER_PASSWORD")", "temporary": false}]
}
JSON
  kcadm add-roles -r "$REALM" --uusername "$username" --rolename "$role"
  echo "Created $username ($role)"
done

# riaride-backend's secret is generated when Keycloak imports the realm, so a new stack's .env does
# not have it, or still has the one of a realm since re-imported (down -v), and guest sign-up and
# the technician checks then fail (the Admin API answers 401). Copies it into .env when it differs
# and, if the backend is running, recreates it so it reads the secret. The secret is never printed.
backend_client="$(kcadm get clients -r "$REALM" -q clientId=riaride-backend --fields id --format csv --noquotes)"
backend_secret="$(kcadm get "clients/$backend_client/client-secret" -r "$REALM" \
  | sed -n 's/.*"value" *: *"\([^"]*\)".*/\1/p')"
if [[ -z "$backend_secret" ]]; then
  echo "Could not read the riaride-backend client secret from Keycloak." >&2
  exit 1
fi
if [[ "$(sed -n 's/^KEYCLOAK_BACKEND_CLIENT_SECRET=//p' "$ENV_FILE")" != "$backend_secret" ]]; then
  grep -v '^KEYCLOAK_BACKEND_CLIENT_SECRET=' "$ENV_FILE" > "$ENV_FILE.tmp" || true
  printf 'KEYCLOAK_BACKEND_CLIENT_SECRET=%s\n' "$backend_secret" >> "$ENV_FILE.tmp"
  chmod 600 "$ENV_FILE.tmp"
  mv "$ENV_FILE.tmp" "$ENV_FILE"
  echo "Wrote the riaride-backend client secret to infra/.env"
  if [[ -n "$(docker compose -f "$INFRA_DIR/compose.yaml" ps --status running -q backend)" ]]; then
    docker compose -f "$INFRA_DIR/compose.yaml" --profile app up -d --wait backend
    echo "Recreated the backend with the secret"
  fi
fi

# Demo data (RIA-124): with the backend's `demo` profile, the seed's guest and tickets carry
# placeholders for Keycloak ids, which only exist once the users above do. Links them to
# guest.demo and technician.rodaleve. Without the demo data (or before the backend has migrated
# the database) there is nothing to link.
user_id() {
  kcadm get users -r "$REALM" -q exact=true -q username="$1" --fields id --format csv --noquotes
}
# The database and its user come from the container's own environment (compose.yaml).
psql_riaride() {
  docker compose -f "$INFRA_DIR/compose.yaml" exec -T postgres sh -c \
    'exec psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -qtA "$@"' psql "$@"
}
if [[ "$(psql_riaride -c "select count(*) from information_schema.tables where table_name = 'guest'")" == "1" ]]; then
  guest_id="$(user_id guest.demo)"
  technician_id="$(user_id technician.rodaleve)"
  # An empty id would overwrite the placeholders, and a later run could not link them any more.
  if [[ -z "$guest_id" || -z "$technician_id" ]]; then
    echo "Could not find guest.demo or technician.rodaleve in Keycloak; the demo data is not linked." >&2
    exit 1
  fi
  psql_riaride \
    -c "update guest set keycloak_id = '$guest_id' where keycloak_id = 'demo-guest'" \
    -c "update maintenance_ticket set technician_id = '$technician_id' where technician_id = 'demo-technician'"
  echo "Linked the demo data, if any, to guest.demo and technician.rodaleve"
fi

cat <<EOF2

Done. Get a token, for example:
  curl -s -d grant_type=password -d client_id=$DEV_CLIENT -d username=manager.praia \\
    --data-urlencode "password=\$DEV_USER_PASSWORD" \\
    http://localhost:8180/realms/$REALM/protocol/openid-connect/token
EOF2
