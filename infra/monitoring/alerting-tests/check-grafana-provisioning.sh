#!/usr/bin/env bash
# Checks that Grafana loads the alerting provisioning as written (RIA-143): it starts Prometheus,
# Loki and Grafana from infra/compose.yaml with the example settings, and asks Grafana's API for
# - the five SLO rules, each with the very query of slo-rules.yaml: Grafana replaces $NAME in
#   provisioning files, so a query that lost part of itself would show here;
# - the email contact point, with its addresses taken from ALERT_EMAIL_TO, not the literal name;
# - the notification policy that sends every alert to it;
# - and that Grafana's own log holds none of the SMTP settings or recipients: the Logs workflow
#   prints the containers' logs in public Actions runs.
# A broken file stops Grafana at startup, which this finds before a deploy does.
#
# It runs as its own Compose project on its own ports, so it never touches the local "riaride"
# stack. Needs Docker, curl and jq. Run from anywhere.
set -euo pipefail

# shellcheck source=infra/monitoring/alerting-tests/lib.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"

export GRAFANA_PORT=13000 PROMETHEUS_PORT=19090
base="http://127.0.0.1:$GRAFANA_PORT"
# Synthetic email settings, as staging sets them, so the log check has values to look for.
export SMTP_HOST=smtp.riaride-check.invalid:587 SMTP_USER=smtp-user@riaride-check.invalid
export SMTP_PASSWORD=not-a-secret SMTP_FROM=alerts-from@riaride-check.invalid
export ALERT_EMAIL_TO=team@riaride-check.invalid
expected_addresses="$ALERT_EMAIL_TO"
# The example admin password.
admin="admin:change-me"

compose() {
  docker compose -p riaride-alerting-check --env-file "$INFRA_DIR/.env.example" \
    -f "$INFRA_DIR/compose.yaml" --profile monitoring "$@"
}
cleanup() {
  compose down -v --remove-orphans >/dev/null 2>&1 || true
}
trap cleanup EXIT

fail() {
  echo "FAILED: $*" >&2
  compose logs grafana 2>/dev/null | tail -n 40 >&2
  exit 1
}

if ! started="$(compose up -d --quiet-pull prometheus loki grafana 2>&1)"; then
  echo "$started" >&2
  fail "the monitoring services did not start"
fi
curl -fs --retry 30 --retry-delay 2 --retry-all-errors "$base/api/health" >/dev/null ||
  fail "Grafana did not start"

api() {
  curl -fsS -u "$admin" "$base$1"
}

loaded() {
  api /api/v1/provisioning/alert-rules | jq -c '[.[] |
    {uid, expr: (.data[] | select(.refId == "A") | .model.expr)}] | sort_by(.uid)'
}
expected_rules="$(slo_rules_json | jq -c '[.groups[].rules[] |
  {uid, expr: (.data[] | select(.refId == "A") | .model.expr)}] | sort_by(.uid)')"
# Grafana may answer /api/health before it has provisioned the alerting files: wait up to a
# minute for every rule and the contact point to be there before comparing them.
for _ in $(seq 30); do
  loaded_rules="$(loaded || echo '[]')"
  if [[ "$(jq length <<<"$loaded_rules")" == "$(jq length <<<"$expected_rules")" ]] &&
    api /api/v1/provisioning/contact-points | jq -e 'any(.[]; .name == "riaride-team")' >/dev/null; then
    break
  fi
  sleep 2
done
if [[ "$loaded_rules" != "$expected_rules" ]]; then
  fail "the alert rules Grafana loaded differ from slo-rules.yaml:
loaded:   $loaded_rules
expected: $expected_rules"
fi
echo "Grafana loaded the $(jq length <<<"$loaded_rules") SLO alert rules as written"

addresses="$(api /api/v1/provisioning/contact-points |
  jq -r '[.[] | select(.name == "riaride-team" and .type == "email")] | first | .settings.addresses // empty')"
if [[ "$addresses" != "$expected_addresses" ]]; then
  fail "the riaride-team email contact point sends to '$addresses', not '$expected_addresses'"
fi
echo "The riaride-team contact point emails ALERT_EMAIL_TO"

receiver="$(api /api/v1/provisioning/policies | jq -r '.receiver')"
if [[ "$receiver" != "riaride-team" ]]; then
  fail "the notification policy sends to '$receiver', not riaride-team"
fi
echo "Every alert goes to riaride-team"

# Read the log first: with pipefail, "compose logs | grep -q" would count grep's early exit as a
# failed pipeline, and miss the very match it looks for.
grafana_log="$(compose logs grafana 2>/dev/null)"
for value in "$SMTP_HOST" "$SMTP_USER" "$SMTP_PASSWORD" "$SMTP_FROM" "$ALERT_EMAIL_TO"; do
  if grep -qF "$value" <<<"$grafana_log"; then
    fail "Grafana's log shows the email setting '$value'"
  fi
done
echo "Grafana's log shows none of the email settings"

# RIA-175: verify that both dashboards load in Grafana with every panel, query and datasource.
datasource_uids="$(api /api/datasources | jq -c '[.[].uid] | sort')"
for dashboard_file in \
  "$INFRA_DIR/monitoring/grafana/dashboards/technical-metrics.json" \
  "$INFRA_DIR/monitoring/grafana/dashboards/riaride-deployment.json"; do
  uid="$(jq -r '.uid' "$dashboard_file")"
  expected_count="$(jq '.panels | length' "$dashboard_file")"
  loaded_dash="$(api "/api/dashboards/uid/$uid")"
  loaded_count="$(jq '.dashboard.panels | length' <<<"$loaded_dash")"
  if [[ "$loaded_count" != "$expected_count" ]]; then
    fail "Dashboard '$uid' loaded $loaded_count panels, expected $expected_count"
  fi
  bad_panels="$(jq -c '[.dashboard.panels[] | select(.type != "row") |
    select((.title // "") == "" or ((.targets // []) | length == 0) or
           any((.targets // [])[]; (.expr // "") == ""))] | map(.title // .id)' <<<"$loaded_dash")"
  if [[ "$bad_panels" != "[]" ]]; then
    fail "Dashboard '$uid' has panels missing title or query expr: $bad_panels"
  fi
  missing_ds="$(jq -c --argjson valid "$datasource_uids" '
    [.dashboard.panels[] | select(.type != "row") | .datasource.uid? // empty] +
    [.dashboard.panels[] | select(.type != "row") | .targets[]? | .datasource.uid? // empty] |
    map(select(startswith("$") | not)) | unique |
    map(select(. as $d | ($valid | index($d)) == null))' <<<"$loaded_dash")"
  if [[ "$missing_ds" != "[]" ]]; then
    fail "Dashboard '$uid' references unknown datasource UIDs: $missing_ds (known: $datasource_uids)"
  fi
  echo "Dashboard '$uid' loaded with $loaded_count panels, valid queries and datasources"
done
