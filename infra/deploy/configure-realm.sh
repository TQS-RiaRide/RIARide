#!/usr/bin/env bash
# Points the realm of a deployed stack at its public address. Keycloak imports
# infra/keycloak/riaride-realm.json only on the first start, and that file (shared with the
# backend's tests) allows redirects to localhost only. This script sets, on every deploy:
# - riaride-spa: redirect URIs, web origins and post-logout redirects to PUBLIC_URL;
# - riaride-backend: the client secret, to the KEYCLOAK_BACKEND_CLIENT_SECRET setting,
#   so the backend and Keycloak always agree without copying a generated secret by hand.
# Run by deploy.sh, with the environment's settings in the process environment (lib.sh).
# Idempotent. Secrets reach kcadm through stdin or the container's environment, never as
# process arguments (visible with ps).
#
# Usage: infra/deploy/configure-realm.sh staging|production
set -euo pipefail

# shellcheck source=infra/deploy/lib.sh
source "$(dirname "$0")/lib.sh"
load_environment "${1:-}"
REALM=riaride

kcadm() {
  stack exec -T keycloak /opt/keycloak/bin/kcadm.sh "$@"
}

# The admin password comes from the container's own environment (compose.yaml); the single
# quotes keep the variable names unexpanded on the host.
kcadm_login() {
  # shellcheck disable=SC2016 # expanded in the container, on purpose
  stack exec -T keycloak sh -c \
    'KC_CLI_PASSWORD="$KC_BOOTSTRAP_ADMIN_PASSWORD" exec /opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080/auth --realm master --user "$KC_BOOTSTRAP_ADMIN_USERNAME"'
}

json_escape() {
  local value=${1//\\/\\\\}
  printf '%s' "${value//\"/\\\"}"
}

client_uuid() {
  local id
  id="$(kcadm get clients -r "$REALM" -q clientId="$1" --fields id --format csv --noquotes)"
  if [[ -z "$id" ]]; then
    echo "Client $1 not found in realm $REALM." >&2
    exit 1
  fi
  printf '%s' "$id"
}

logged_in=false
for _ in $(seq 1 30); do
  if kcadm_login >/dev/null 2>&1; then
    logged_in=true
    break
  fi
  sleep 2
done
if [[ "$logged_in" != true ]]; then
  echo "Could not log in to Keycloak's admin API in the $ENV_NAME stack." >&2
  exit 1
fi

origin="$(json_escape "$PUBLIC_URL")"
# -s sets single fields, so the client's other attributes (PKCE) are kept. The address is not
# secret, so it may appear in the arguments.
kcadm update "clients/$(client_uuid riaride-spa)" -r "$REALM" \
  -s "redirectUris=[\"$origin/*\"]" \
  -s "webOrigins=[\"$origin\"]" \
  -s "attributes.\"post.logout.redirect.uris\"=$origin/*"
echo "riaride-spa now redirects to $PUBLIC_URL"

kcadm update "clients/$(client_uuid riaride-backend)" -r "$REALM" -f - <<JSON
{"secret": "$(json_escape "$KEYCLOAK_BACKEND_CLIENT_SECRET")"}
JSON
echo "riaride-backend secret set from KEYCLOAK_BACKEND_CLIENT_SECRET"
