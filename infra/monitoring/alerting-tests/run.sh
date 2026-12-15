#!/usr/bin/env bash
# Tests the Grafana alert rules on the SLOs (RIA-143) with Prometheus' own rule tester.
#
# Grafana evaluates the rules, but has no offline tester. Each rule in
# grafana/provisioning/alerting/slo-rules.yaml is a Prometheus query (A) and a threshold on it (C),
# held for a pending period, so this script turns every rule into the equivalent Prometheus
# alerting rule, "(A) > threshold for <pending period>", and runs promtool test rules on it with
# slo-rules.test.yml. The tests therefore check the very expressions, thresholds and periods that
# Grafana loads. A rule of another shape fails the conversion instead of being skipped.
#
# Needs Docker and jq. Run from anywhere: infra/monitoring/alerting-tests/run.sh
set -euo pipefail

# shellcheck source=infra/monitoring/alerting-tests/lib.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
# promtool runs as the image's unprivileged user, which must read the files.
chmod 755 "$work"

# JSON is valid YAML, so promtool reads the generated file as it is.
slo_rules_json | jq '
  def query($ref): [.data[] | select(.refId == $ref)] |
    if length == 1 then .[0] else error("rule needs exactly one query \($ref)") end;
  {groups: [{name: "slo", rules: [.groups[].rules[] |
    if .condition != "C" then error("\(.uid): the condition must be C") else . end |
    query("C").model as $c |
    if $c.type != "threshold" or $c.expression != "A" then
      error("\(.uid): C must be a threshold on A")
    else . end |
    ({gt: ">", lt: "<"}[$c.conditions[0].evaluator.type]
      // error("\(.uid): unsupported evaluator \($c.conditions[0].evaluator.type)")) as $op |
    {
      alert: .uid,
      expr: "(\(query("A").model.expr)) \($op) \($c.conditions[0].evaluator.params[0])",
      for: .for,
      labels: {slo: .labels.slo}
    }
  ]}]}' >"$work/slo-rules.generated.yml"
cp "$ALERTING_TESTS_DIR/slo-rules.test.yml" "$work/"
chmod 644 "$work"/*

promtool() {
  docker run --rm --entrypoint promtool -v "$work:/work:ro" -w /work "$PROMETHEUS_IMAGE" "$@"
}
promtool check rules slo-rules.generated.yml
promtool test rules slo-rules.test.yml
