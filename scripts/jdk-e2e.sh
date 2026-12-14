#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
export USER_STORIES_DIR="${USER_STORIES_DIR:-$REPO_ROOT/../user-stories}"
export ADMIN_USER="${ADMIN_USER:-admin}"
export ADMIN_PASS="${ADMIN_PASS:-admax}"

exec bash "$REPO_ROOT/scripts/run-jdk-acceptance.sh"