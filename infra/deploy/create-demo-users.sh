#!/usr/bin/env bash
# Creates the synthetic users of a deployed stack (a manager per hotel, an operator, a technician,
# an admin and a guest) and links the demo data to them. Run by deploy.sh, with the environment's
# settings in the process environment (lib.sh).
#
# Create-only: a user is created once and never modified by a later deploy, so an account an admin
# disabled or gave another role stays that way. No client is created, so the password grant of the
# local stack's dev client does not exist in a deployed realm.
#
# Each role has its own password secret (DEMO_ADMIN_PASSWORD, DEMO_OPERATOR_PASSWORD,
# DEMO_TECHNICIAN_PASSWORD, DEMO_MANAGER_PASSWORD, DEMO_GUEST_PASSWORD), and no two may be equal.
# Staging requires all of them; production requires the guest's only and creates a staff account
# only while its secret is set (lib.sh).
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

password_setting() {
  case "$1" in
    ADMIN) echo DEMO_ADMIN_PASSWORD ;;
    OPERATOR) echo DEMO_OPERATOR_PASSWORD ;;
    TECHNICIAN) echo DEMO_TECHNICIAN_PASSWORD ;;
    HOTEL_MANAGER) echo DEMO_MANAGER_PASSWORD ;;
    GUEST) echo DEMO_GUEST_PASSWORD ;;
    *)
      echo "No password setting for the role '$1'." >&2
      return 1
      ;;
  esac
}

wait_for_keycloak

for entry in "${DEMO_USERS[@]}"; do
  IFS=';' read -r username _ _ role _ <<<"$entry"
  setting="$(password_setting "$role")"
  if [[ -z "${!setting:-}" ]]; then
    echo "User $username not created: $setting is not set"
    continue
  fi
  create_user_if_missing "$entry" "${!setting}"
done

link_demo_data
# The deployment must not pass without the demo data (the backend's `demo` profile).
if [[ "$(psql_riaride -c "select count(*) from guest where id = '$DEMO_GUEST_ID' and keycloak_id <> 'demo-guest'")" != "1" ]]; then
  echo "The demo data is missing from $ENV_NAME: see the backend's logs." >&2
  exit 1
fi
