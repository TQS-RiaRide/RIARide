#!/usr/bin/env bash
# Shared by create-dev-users.sh (local stack) and infra/deploy/create-demo-users.sh (staging and
# production): the synthetic users of the realm and the link between them and the demo data.
# Sourced, not executed. It creates users only, never a client.
#
# The caller defines `compose_cmd`, Docker Compose on its stack, and KC_SERVER, Keycloak's address
# inside its container. Passwords reach kcadm through stdin or the container's environment, never
# as process arguments (visible with ps).

REALM=riaride
# The demo guest of infra's demo data (R__demo_data.sql).
DEMO_GUEST_ID=0b05babb-f6a4-583d-9ce9-7c22931f7de9

# username;first name;last name;realm role (empty for none);hotel_id (empty when not a hotel manager)
# shellcheck disable=SC2034 # read by the scripts that source this file
DEMO_USERS=(
  "manager.centro;Joana;Matos;HOTEL_MANAGER;00000000-0000-0000-0000-000000000001"
  "manager.praia;Rui;Pacheco;HOTEL_MANAGER;00000000-0000-0000-0000-000000000002"
  "manager.salinas;Marta;Cunha;HOTEL_MANAGER;00000000-0000-0000-0000-000000000003"
  "operator.rodaleve;Hugo;Simões;OPERATOR;"
  "technician.rodaleve;Sara;Lopes;TECHNICIAN;"
  "admin.riaride;Ana;Teixeira;ADMIN;"
  "guest.demo;Tomás;Ferreira;GUEST;"
)

kcadm() {
  compose_cmd exec -T keycloak /opt/keycloak/bin/kcadm.sh "$@"
}

# Logs in with the admin credentials from the container's own environment (compose.yaml): the
# single quotes keep the variable names unexpanded on the host.
kcadm_login() {
  # shellcheck disable=SC2016 # expanded in the container, on purpose
  compose_cmd exec -T keycloak sh -c \
    'KC_CLI_PASSWORD="$KC_BOOTSTRAP_ADMIN_PASSWORD" exec /opt/keycloak/bin/kcadm.sh config credentials --server "$1" --realm master --user "$KC_BOOTSTRAP_ADMIN_USERNAME"' \
    kcadm_login "$KC_SERVER"
}

# Waits up to two minutes for Keycloak's admin API, then logs in; fails if it never answers.
wait_for_keycloak() {
  local attempt
  for attempt in $(seq 1 60); do
    if kcadm_login >/dev/null 2>&1; then
      return 0
    fi
    sleep 2
  done
  echo "Could not log in to Keycloak's admin API after $attempt attempts." >&2
  return 1
}

json_escape() {
  local value=${1//\\/\\\\}
  printf '%s' "${value//\"/\\\"}"
}

user_id() {
  kcadm get users -r "$REALM" -q exact=true -q username="$1" --fields id --format csv --noquotes
}

# create_user_if_missing <DEMO_USERS entry> <password>: an existing user is never modified, so a
# password, a disabled account or a changed role stays. A user whose role cannot be given is
# removed again, so the next run creates them whole.
create_user_if_missing() {
  local username first last role hotel attributes="{}"
  IFS=';' read -r username first last role hotel <<<"$1"
  if [[ -n "$(user_id "$username")" ]]; then
    echo "User $username exists, not created again"
    return 0
  fi
  if [[ -n "$hotel" ]]; then
    attributes="{\"hotel_id\": [\"$hotel\"]}"
  fi
  # The user, password included, goes through stdin. Errors stay on stderr, so a failure shows
  # its reason.
  kcadm create users -r "$REALM" -i -f - >/dev/null <<JSON
{
  "username": "$username",
  "enabled": true,
  "email": "$username@example.test",
  "emailVerified": true,
  "firstName": "$first",
  "lastName": "$last",
  "attributes": $attributes,
  "credentials": [{"type": "password", "value": "$(json_escape "$2")", "temporary": false}]
}
JSON
  if [[ -n "$role" ]] && ! kcadm add-roles -r "$REALM" --uusername "$username" --rolename "$role"; then
    kcadm delete "users/$(user_id "$username")" -r "$REALM"
    echo "Could not give $username the role $role; the user was not created." >&2
    return 1
  fi
  echo "Created $username (${role:-no role})"
}

# The database and its user come from the container's own environment (compose.yaml).
psql_riaride() {
  # shellcheck disable=SC2016 # expanded in the container, on purpose
  compose_cmd exec -T postgres sh -c \
    'exec psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -qtA "$@"' psql "$@"
}

# With the backend's `demo` profile (RIA-124), the seed's guest and tickets carry placeholders for
# Keycloak ids, which only exist once the users do. Links them to guest.demo and
# technician.rodaleve, each if that user exists. Without the demo data (or before the backend has
# migrated the database) there is nothing to link.
link_demo_data() {
  local tables guest_id technician_id
  tables="$(psql_riaride -c "select count(*) from information_schema.tables where table_name = 'guest'")"
  if [[ "$tables" != "1" ]]; then
    return 0
  fi
  guest_id="$(user_id guest.demo)"
  technician_id="$(user_id technician.rodaleve)"
  # An empty id would overwrite the placeholders, and a later run could not link them any more.
  if [[ -n "$guest_id" ]]; then
    psql_riaride -c "update guest set keycloak_id = '$guest_id' where id = '$DEMO_GUEST_ID'"
  fi
  if [[ -n "$technician_id" ]]; then
    psql_riaride \
      -c "update maintenance_ticket set technician_id = '$technician_id' where technician_id = 'demo-technician'"
  fi
  echo "Linked the demo data, if any, to the demo users that exist"
}
