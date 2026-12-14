#!/usr/bin/env bash
# Points the realm of a deployed stack at its public address. Keycloak imports
# infra/keycloak/riaride-realm.json only on the first start, and that file (shared with the
# backend's tests) allows redirects to localhost only. This script sets, on every deploy:
# - riaride-spa: redirect URIs, web origins and post-logout redirects to PUBLIC_URL;
# - riaride-backend: the client secret, to the KEYCLOAK_BACKEND_CLIENT_SECRET setting,
#   so the backend and Keycloak always agree without copying a generated secret by hand, and the
#   kc-admin-api scope Keycloak 26.8.2 asks of a client that calls its Admin API.
# Run by deploy.sh, with the environment's settings in the process environment (lib.sh).
# Idempotent. Secrets reach kcadm through stdin or the container's environment, never as
# process arguments (visible with ps).
#
# Usage: infra/deploy/configure-realm.sh staging|production
set -euo pipefail

# shellcheck source=infra/deploy/lib.sh
source "$(dirname "$0")/lib.sh"
load_environment "${1:-}"
compose_cmd() {
  stack "$@"
}
KC_SERVER=http://localhost:8080/auth
# shellcheck source=infra/keycloak/users-lib.sh
source "$INFRA_DIR/keycloak/users-lib.sh"
# shellcheck source=infra/keycloak/admin-api-scope-lib.sh
source "$INFRA_DIR/keycloak/admin-api-scope-lib.sh"

client_uuid() {
  local id
  id="$(kcadm get clients -r "$REALM" -q clientId="$1" --fields id --format csv --noquotes)"
  if [[ -z "$id" ]]; then
    echo "Client $1 not found in realm $REALM." >&2
    exit 1
  fi
  printf '%s' "$id"
}

wait_for_keycloak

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
grant_admin_api_scope "$(client_uuid riaride-backend)"
