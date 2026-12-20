#!/usr/bin/env bash
# Shared by infra/deploy/loadtest-data.sh (staging) and infra/loadtest/loadtest-data-local.sh
# (local stack): seeds and removes the data of the k6 book-and-start load test
# (load/book-and-start.js). Sourced, not executed.
#
# The caller defines `compose_cmd`, Docker Compose on its stack, and KC_SERVER, Keycloak's address
# inside its container, as infra/keycloak/users-lib.sh requires, then sources that file and this
# one. Passwords reach kcadm through stdin, never as process arguments (visible with ps).

LOADTEST_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LOADTEST_GUESTS=50

# The numbers of the virtual users: 001 to 050.
loadtest_numbers() {
  seq -f '%03g' 1 "$LOADTEST_GUESTS"
}

# loadtest_apply_sql <file>...: runs the files in one transaction, so a failure changes nothing.
loadtest_apply_sql() {
  cat "$@" | psql_riaride -1 -f -
}

# loadtest_create_users <password>: the guests loadtest.001 to loadtest.050. Created once and kept
# by `remove`, like the demo users.
loadtest_create_users() {
  local number
  for number in $(loadtest_numbers); do
    create_user_if_missing "loadtest.$number;Load;Test $number;GUEST;" "$1" >/dev/null
  done
  echo "The $LOADTEST_GUESTS loadtest users exist"
}

# Replaces the seed's placeholder keycloak_id with the id of each guest's Keycloak user, in one
# update. Fails unless every guest was linked.
loadtest_link_users() {
  local rows values updated
  rows="$(kcadm get users -r "$REALM" -q username=loadtest. -q max=100 \
    --fields id,username --format csv --noquotes)"
  values="$(awk -F, '$2 ~ /^loadtest\.[0-9][0-9][0-9]$/ { printf "%s(\x27%s\x27, \x27%s\x27)", sep, $2, $1; sep = ", " }' <<<"$rows")"
  if [[ -z "$values" ]]; then
    echo "No loadtest user found in Keycloak." >&2
    return 1
  fi
  updated="$(psql_riaride -c "with linked as (
      update guest set keycloak_id = v.id from (values $values) v(username, id)
      where guest.email = v.username || '@example.test' returning 1)
    select count(*) from linked")"
  if [[ "$updated" != "$LOADTEST_GUESTS" ]]; then
    echo "Linked $updated loadtest guests to Keycloak users, expected $LOADTEST_GUESTS." >&2
    return 1
  fi
  echo "Linked the $LOADTEST_GUESTS loadtest guests to their Keycloak users"
}

# Clears the retained registrations of the LT- bikes, so a restarted simulator forgets them. The
# broker allows anonymous clients on the Compose network (infra/mosquitto/mosquitto.conf).
loadtest_clear_registrations() {
  # The numbers come from the host: the broker's image has busybox, whose seq has no -f.
  # shellcheck disable=SC2016 # expanded in the container, on purpose
  # shellcheck disable=SC2046 # one argument per number, on purpose
  compose_cmd exec -T mosquitto sh -c \
    'for n in "$@"; do
       mosquitto_pub -h 127.0.0.1 -r -n -q 1 -t "riaride/vehicles/LT-$n/registration" || exit 1
     done' clear $(loadtest_numbers)
  echo "Cleared the retained registrations of the LT- bikes"
}

# The backend announces every stored bike when it starts, and the restarted simulator learns them
# from those registrations, so it answers the unlock and lock of the LT- bikes (BR13).
# loadtest_restart_platform [fault probability]: the simulator's FAULT_PROBABILITY until the next
# restart, else compose.yaml's. A fault takes a bike out of service (RIA-97), and with it the one
# virtual user that rides it, which would fail the run for a reason that is not an SLO; `up`
# recreates the simulator when the value changes.
loadtest_restart_platform() {
  compose_cmd restart backend simulator
  if [[ -n "${1:-}" ]]; then
    SIMULATOR_FAULT_PROBABILITY="$1" compose_cmd up -d --pull never --wait --wait-timeout 300 backend simulator
  else
    (
      unset SIMULATOR_FAULT_PROBABILITY
      compose_cmd up -d --pull never --wait --wait-timeout 300 backend simulator
    )
  fi
}

# Resets the data before a run: one bookable bike, guest and stay pass per virtual user.
loadtest_seed() {
  : "${LOADTEST_GUEST_PASSWORD:?set LOADTEST_GUEST_PASSWORD, the password of the loadtest users}"
  loadtest_apply_sql "$LOADTEST_DIR/remove.sql" "$LOADTEST_DIR/seed.sql"
  echo "Reset the loadtest data"
  wait_for_keycloak
  loadtest_create_users "$LOADTEST_GUEST_PASSWORD"
  loadtest_link_users
  # No random faults during the run; `remove` restores them.
  loadtest_restart_platform 0
}

# Cleans up after a run. The Keycloak users stay, so the next seed does not create them again.
loadtest_remove() {
  loadtest_apply_sql "$LOADTEST_DIR/remove.sql"
  echo "Removed the loadtest data"
  loadtest_clear_registrations
  loadtest_restart_platform
}

# loadtest_run seed|remove
loadtest_run() {
  case "${1:-}" in
    seed) loadtest_seed ;;
    remove) loadtest_remove ;;
    *)
      echo "Unknown action '${1:-}': use seed or remove." >&2
      exit 2
      ;;
  esac
}
