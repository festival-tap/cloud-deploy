#!/usr/bin/env bash
set -euo pipefail

: "${BASE_URL:?BASE_URL is required}"
: "${UI_TARGET:=aws-s3}"

echo "TODO: Publish static UI bundle (target=${UI_TARGET}, BASE_URL=${BASE_URL})"
