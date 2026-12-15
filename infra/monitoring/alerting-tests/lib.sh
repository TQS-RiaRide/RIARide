#!/usr/bin/env bash
# Shared by the alert rule checks (RIA-143): the pinned images and the rules file.
# shellcheck disable=SC2034 # used by the scripts that source this file

ALERTING_TESTS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
INFRA_DIR="$(cd "$ALERTING_TESTS_DIR/../../.." && pwd)/infra"
SLO_RULES="$ALERTING_TESTS_DIR/../grafana/provisioning/alerting/slo-rules.yaml"

# Pinned by digest; Prometheus is the image infra-lint.yml checks its config with.
YQ_IMAGE=mikefarah/yq@sha256:fa87b3ad7c976c0bed64906caf15d7038da29b47d70259a613aa7694de6dc71b
PROMETHEUS_IMAGE=prom/prometheus:v3@sha256:e04987641b57704f408e31f6373ba4138ecf27cb4a165d24aabb6c38fddd0f06

# Prints the alert rules file as JSON, for jq.
slo_rules_json() {
  if [[ ! -f "$SLO_RULES" ]]; then
    echo "Missing $SLO_RULES" >&2
    return 1
  fi
  docker run --rm -i "$YQ_IMAGE" -o=json '.' <"$SLO_RULES"
}
