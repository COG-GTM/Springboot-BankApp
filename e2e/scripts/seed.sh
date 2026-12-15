#!/usr/bin/env bash
# Load e2e/seed/seed.js into MongoDB. Idempotent.
# Targets the e2e Compose stack by default; set E2E_SEED_CONTAINER to seed a
# standalone container instead (e.g. E2E_SEED_CONTAINER=bankapp-mongo for a
# local `./mvnw spring-boot:run`).
set -euo pipefail
source "$(dirname "$0")/common.sh"

# Copy the script into the container and run it as a file (script mode, quiet output).
RUN_SEED='cat > /tmp/seed.js && mongosh --quiet "$1" /tmp/seed.js'

cd "$REPO_ROOT"
if [ -n "${E2E_SEED_CONTAINER:-}" ]; then
  docker exec -i "$E2E_SEED_CONTAINER" sh -c "$RUN_SEED" seed "$DB_NAME" < "$E2E_DIR/seed/seed.js"
else
  "${COMPOSE[@]}" exec -T mongo sh -c "$RUN_SEED" seed "$DB_NAME" < "$E2E_DIR/seed/seed.js"
fi
