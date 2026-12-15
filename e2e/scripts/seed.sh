#!/usr/bin/env bash
# Load e2e/seed/seed.js into the running MongoDB container. Idempotent.
# --eval (not stdin) so a failing write exits non-zero instead of continuing in the REPL.
set -euo pipefail
source "$(dirname "$0")/common.sh"

cd "$REPO_ROOT"
"${COMPOSE[@]}" exec -T mongo \
  mongosh --quiet "mongodb://localhost:27017/$DB_NAME?replicaSet=rs0" --eval "$(cat "$E2E_DIR/seed/seed.js")"
echo "Seed data loaded into $DB_NAME"
