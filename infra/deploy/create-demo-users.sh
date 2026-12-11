#!/usr/bin/env bash
# Creates the synthetic users of a deployed stack (a manager per hotel, an operator, a technician,
# an admin and a guest) and links the demo data to them. Run by deploy.sh, with the environment's
# settings in the process environment (lib.sh).
#
# Idempotent: a user is created once; on every deploy their password is set again to the
# DEMO_USER_PASSWORD secret (so changing the secret rotates it), their account enabled and their
# role given back. No client is created, so the password grant stays off in the deployed realm.
#
# Usage: infra/deploy/create-demo-users.sh staging|production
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

wait_for_keycloak

for entry in "${DEMO_USERS[@]}"; do
  IFS=';' read -r username _ _ role _ <<<"$entry"
  create_user_if_missing "$entry" "$DEMO_USER_PASSWORD"
  id="$(user_id "$username")"
  # -n: reset-password has nothing to read and merge. The password goes through stdin.
  kcadm update "users/$id/reset-password" -r "$REALM" -n -f - <<JSON
{"type": "password", "value": "$(json_escape "$DEMO_USER_PASSWORD")", "temporary": false}
JSON
  kcadm update "users/$id" -r "$REALM" -s enabled=true
  kcadm add-roles -r "$REALM" --uusername "$username" --rolename "$role"
done
echo "Demo users have the password of the DEMO_USER_PASSWORD secret"

link_demo_data
# The deployment must not pass without the demo data (the backend's `demo` profile).
if [[ "$(psql_riaride -c "select count(*) from guest where id = '$DEMO_GUEST_ID' and keycloak_id <> 'demo-guest'")" != "1" ]]; then
  echo "The demo data is missing from $ENV_NAME: see the backend's logs." >&2
  exit 1
fi
