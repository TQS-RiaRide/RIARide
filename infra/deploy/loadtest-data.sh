#!/usr/bin/env bash
# Seeds or removes the data of the k6 book-and-start load test (load/book-and-start.js) on
# staging. Run on the VM by the Load workflow (.github/workflows/load.yml), with the staging
# environment's secrets and variables in the process environment (lib.sh): `seed` before a run,
# which also needs LOADTEST_GUEST_PASSWORD, and `remove` after it, so the loadtest hubs, bikes and
# guests never stay on staging's dashboards. The database is not reachable from outside the VM.
#
# Staging only: the load test never runs against production.
#
# Usage: infra/deploy/loadtest-data.sh staging seed|remove
set -euo pipefail

if [[ "${1:-}" == production ]]; then
  echo "The load test runs against staging only." >&2
  exit 2
fi

# shellcheck source=infra/deploy/lib.sh
source "$(dirname "$0")/lib.sh"
load_environment "${1:-}"

# compose.deploy.yaml needs the tag of the images the stack runs: by default the running backend's.
if [[ -z "${IMAGE_TAG:-}" ]]; then
  image="$(docker inspect "riaride-$ENV_NAME-backend-1" --format '{{.Config.Image}}')"
  IMAGE_TAG="${image##*:}"
fi
export IMAGE_TAG
echo "$ENV_NAME runs $IMAGE_TAG"

compose_cmd() {
  stack "$@"
}
KC_SERVER=http://localhost:8080/auth
# shellcheck source=infra/keycloak/users-lib.sh
source "$INFRA_DIR/keycloak/users-lib.sh"
# shellcheck source=infra/loadtest/loadtest-lib.sh
source "$INFRA_DIR/loadtest/loadtest-lib.sh"

loadtest_run "${2:-}"
