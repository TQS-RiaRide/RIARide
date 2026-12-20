#!/usr/bin/env bash
# Seeds or removes the data of the k6 book-and-start load test (load/book-and-start.js) on the
# local stack (infra/compose.yaml, with the app and sim profiles). `seed` resets the data before a
# run and needs LOADTEST_GUEST_PASSWORD, the password of the Keycloak users loadtest.001 to
# loadtest.050, in the environment; `remove` cleans up after it. Never run against staging or
# production: staging has infra/deploy/loadtest-data.sh.
#
# Usage, from the repository root:
#   LOADTEST_GUEST_PASSWORD=... infra/loadtest/loadtest-data-local.sh seed
#   infra/loadtest/loadtest-data-local.sh remove
set -euo pipefail

INFRA_DIR="$(cd "$(dirname "$0")/.." && pwd)"

# Only the local stack: refuse a Docker daemon reached over the network (DOCKER_HOST or a remote
# context), as create-dev-users.sh does.
docker_endpoint="${DOCKER_HOST:-$(docker context inspect --format '{{.Endpoints.docker.Host}}' 2>/dev/null || true)}"
case "$docker_endpoint" in
  unix://* | npipe://* | "") ;;
  *)
    echo "Refusing to run: Docker endpoint '$docker_endpoint' is not local. This script is for the local stack only." >&2
    exit 1
    ;;
esac

compose_cmd() {
  docker compose -f "$INFRA_DIR/compose.yaml" --profile app --profile sim "$@"
}
KC_SERVER=http://localhost:8080
# shellcheck source=infra/keycloak/users-lib.sh
source "$INFRA_DIR/keycloak/users-lib.sh"
# shellcheck source=infra/loadtest/loadtest-lib.sh
source "$INFRA_DIR/loadtest/loadtest-lib.sh"

loadtest_run "${1:-}"
