#!/usr/bin/env bash
set -euo pipefail

APPLY=0
if [[ "${1:-}" == "--apply" ]]; then
  APPLY=1
elif [[ -n "${1:-}" ]]; then
  echo "Usage: $0 [--apply]" >&2
  exit 2
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CLOUD_DEPLOY_DIR="${SCRIPT_DIR}"

TARGETS=(
  "${CLOUD_DEPLOY_DIR}/scripts/run-all.sh"
  "${CLOUD_DEPLOY_DIR}/scripts/run-auth-acceptance-full.sh"
  "${CLOUD_DEPLOY_DIR}/scripts/run-auth-acceptance.sh"
  "${CLOUD_DEPLOY_DIR}/scripts/run-jdk-acceptance.sh"
  "${CLOUD_DEPLOY_DIR}/scripts/jdk-e2e.sh"
)

FOUND=()
for target in "${TARGETS[@]}"; do
  if [[ -f "${target}" ]]; then
    FOUND+=("${target}")
  fi
done

if [[ ${#FOUND[@]} -eq 0 ]]; then
  echo "No superseded acceptance scripts found."
  exit 0
fi

echo "Superseded acceptance scripts found:"
for f in "${FOUND[@]}"; do
  printf '  - %s\n' "$f"
done

if [[ "${APPLY}" -eq 0 ]]; then
  echo ""
  echo "Dry-run only. Pass --apply to delete these files."
  exit 0
fi

for f in "${FOUND[@]}"; do
  rm -f -- "$f"
  echo "Removed: $f"
done