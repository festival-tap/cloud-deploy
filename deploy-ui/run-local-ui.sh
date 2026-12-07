#!/usr/bin/env bash
set -euo pipefail

: "${BASE_URL:=http://localhost:8080/api/v1}"
: "${UI_PORT:=4200}"

echo "TODO: Serve UI bundle wired to BASE_URL=${BASE_URL} on port ${UI_PORT}"
