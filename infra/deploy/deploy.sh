#!/usr/bin/env bash
# Deploys one environment on the VM: pulls the images tagged IMAGE_TAG from GHCR, recreates the
# stack, waits until every service is healthy, (for staging) deploys the shared monitoring stack, points the realm at the public address, creates the
# demo users and links the demo data to them, checks the public path end to end and removes this
# project's images no container uses any more.
# Run by the Deploy workflow on the self-hosted runner, with the environment's secrets and
# variables in the process environment (infra/deploy/README.md). Images must already be in
# GHCR, and docker logged in to ghcr.io if they are private.
#
# Usage, from a checkout of the deployed commit:
#   infra/deploy/deploy.sh staging sha-<commit>
#   infra/deploy/deploy.sh production iter3
set -euo pipefail

# shellcheck source=infra/deploy/lib.sh
source "$(dirname "$0")/lib.sh"
load_environment "${1:-}"
IMAGE_TAG="${2:?usage: deploy.sh staging|production <image tag>}"
export IMAGE_TAG
WAIT_TIMEOUT_SECONDS=420
IMAGE_SOURCE_LABEL="org.opencontainers.image.source=https://github.com/TQS-RiaRide/RIARide"

echo "Deploying $IMAGE_TAG to $ENV_NAME"
stack pull --quiet --ignore-buildable
stack up -d --remove-orphans --wait --wait-timeout "$WAIT_TIMEOUT_SECONDS"
register_monitoring_target "$ENV_NAME"
"$DEPLOY_DIR/configure-realm.sh" "$ENV_NAME"
remove_monitoring
if [[ "$MONITORING_ENABLED" == true ]]; then
  # The one monitoring stack, for both environments (compose.monitoring.yaml). Its Grafana keeps the
  # password of its first start in grafana-data, so a rotated secret is applied here. The password
  # goes in through the container's environment, never an argument.
  ensure_monitoring_volumes
  monitoring_stack pull --quiet "${MONITORING_SERVICES[@]}"
  # --force-recreate ensures bind-mounted config edits (Prometheus, Alloy, alert rules) apply.
  monitoring_stack up -d --force-recreate --wait --wait-timeout "$WAIT_TIMEOUT_SECONDS" "${MONITORING_SERVICES[@]}"
  # shellcheck disable=SC2016 # $GF_SECURITY_ADMIN_PASSWORD expands inside the container
  monitoring_stack exec -T grafana sh -c 'grafana cli admin reset-admin-password "$GF_SECURITY_ADMIN_PASSWORD"' >/dev/null
fi
"$DEPLOY_DIR/create-demo-users.sh" "$ENV_NAME"

# Smoke test through the edge proxy, as a browser reaches the stack: the backend's health
# through the frontend's nginx, Keycloak's realm under /auth and, where monitoring runs, Grafana's health under /grafana. -k: self-signed certificate.
base="https://127.0.0.1:$HTTPS_PORT"
curl -fsSk --retry 10 --retry-delay 3 --retry-all-errors "$base/api/v1/health" >/dev/null
curl -fsSk --retry 10 --retry-delay 3 --retry-all-errors "$base/auth/realms/riaride" >/dev/null
if [[ "$MONITORING_ENABLED" == true ]]; then
  curl -fsSk --retry 10 --retry-delay 3 --retry-all-errors "$base/grafana/api/health" >/dev/null
  # Confirm Prometheus (running as nobody under rootless Docker) can read the target file and
  # scrape this environment's backend.
  monitoring_stack exec -T prometheus wget -qO- 'http://127.0.0.1:9090/api/v1/targets?state=active' \
    | grep -q "\"environment\":\"$ENV_NAME\""
fi
echo "Smoke test passed at $base"

# Only this project's images that neither stack runs; a rollback pulls its tag again.
docker image prune -af --filter "label=$IMAGE_SOURCE_LABEL" >/dev/null
docker image prune -f >/dev/null
echo "$ENV_NAME runs $IMAGE_TAG"
