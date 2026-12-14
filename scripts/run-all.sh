#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# SPECIFICATION: scripts/run-all.sh
# ==============================================================================
#
# 1. PURPOSE & SCOPE
#    Provides a single zero-friction entry point for local pure-JDK acceptance
#    testing (`com.festivaltap.deploy.jdk`, version 1.1.0). Automatically ensures
#    runner permissions, checks whether the installed Maven artifact is missing
#    or stale (or forced via --build / FORCE_BUILD=1), starts a fresh server via
#    `run-jdk-app.sh` unless `BASE_URL` or `REUSE_SERVER=1` is explicitly
#    requested, polls for readiness, runs the reusable `test-us-*.sh` suite in
#    `${USER_STORIES_DIR}/acceptance-back` (skipping
#    `test-us-06-07-authentication.sh`), prints server logs on failure, and
#    cleans up child processes started by this script on EXIT, INT, TERM, and HUP.
#
# 2. OPERATIONAL NOTES
#    - Always invoke via bash (e.g., `/usr/bin/env bash .../scripts/run-all.sh`),
#      never `/bin/zsh` (`set -u` with `BASH_SOURCE[0]`).
#    - Builds standalone via
#      `mvn -f "$DEPLOY_JDK_DIR/pom.xml" -DskipTests -DskipAcceptance=true install`
#      so `~/.m2/repository` stays current for `run-jdk-app.sh` without
#      recursively re-triggering acceptance hooks during `mvn verify`.
#    - Probes `${BASE_URL}/dispenser` (and `/health` fallbacks), detecting port
#      `8080` if the underlying starter falls back to its default port.
#    - Only stops `SERVER_PID` when `STARTED_BY_US=1` so an externally started
#      server session is never interrupted.
#
# 3. LAUNCH COMMANDS
#    Default run (auto-build if needed, start/stop server):
#      /usr/bin/env bash /Users/alba/mydev/festival-tap/cloud-deploy/scripts/run-all.sh
#    Force rebuild:
#      /usr/bin/env bash /Users/alba/mydev/festival-tap/cloud-deploy/scripts/run-all.sh --build
# ==============================================================================

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CLOUD_DEPLOY_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
DEPLOY_JDK_DIR="${CLOUD_DEPLOY_DIR}/deploy-jdk"
REPO_ROOT="$(cd "${CLOUD_DEPLOY_DIR}/.." && pwd)"

USER_STORIES_DIR="${USER_STORIES_DIR:-${REPO_ROOT}/user-stories}"
ACCEPTANCE_BACK_DIR="${USER_STORIES_DIR}/acceptance-back"
POM_PATH="${DEPLOY_JDK_DIR}/pom.xml"
M2_REPO="${M2_REPO:-${HOME}/.m2/repository}"
FT_VERSION="${FT_VERSION:-1.1.0}"
PERSISTENCE_VERSION="${PERSISTENCE_VERSION:-1.0.0}"
ENGINE_VERSION="${ENGINE_VERSION:-1.0.0}"
REUSE_SERVER="${REUSE_SERVER:-0}"

HOST="${HOST:-127.0.0.1}"
PORT="${PORT:-18080}"
FORCE_BUILD="${FORCE_BUILD:-0}"
TIMEOUT_SEC="${TIMEOUT_SEC:-45}"
SERVER_LOG="/tmp/festival-tap-jdk-${PORT}.log"

SERVER_PID=""
STARTED_BY_US=0
ACTIVE_PORT="${PORT}"

log() {
  printf '[run-all] %s\n' "$*"
}

fail() {
  printf '[run-all] ERROR: %s\n' "$*" >&2
  if [[ -f "${SERVER_LOG}" ]]; then
    printf -- '--- Server log (%s) ---\n' "${SERVER_LOG}" >&2
    cat "${SERVER_LOG}" >&2
    printf -- '-----------------------------------\n' >&2
  fi
  exit 1
}

cleanup() {
  local exit_code=$?
  trap - EXIT INT TERM HUP
  if [[ "${STARTED_BY_US}" -eq 1 && -n "${SERVER_PID}" ]] && kill -0 "${SERVER_PID}" 2>/dev/null; then
    log "Stopping server (PID ${SERVER_PID})..."
    kill "${SERVER_PID}" 2>/dev/null || true
    local waited=0
    while kill -0 "${SERVER_PID}" 2>/dev/null && (( waited < 50 )); do
      sleep 0.1
      waited=$((waited + 1))
    done
    if kill -0 "${SERVER_PID}" 2>/dev/null; then
      kill -9 "${SERVER_PID}" 2>/dev/null || true
    fi
    wait "${SERVER_PID}" 2>/dev/null || true
  fi
  exit "${exit_code}"
}
trap cleanup EXIT INT TERM HUP

for arg in "$@"; do
  case "${arg}" in
    --build|-b) FORCE_BUILD=1 ;;
    *) fail "Unknown argument: ${arg}" ;;
  esac
done

ensure_executable() {
  local target="$1"
  [[ -e "${target}" ]] || fail "Script not found: ${target}"
  if [[ ! -x "${target}" ]]; then
    chmod +x "${target}" 2>/dev/null || fail "Cannot chmod +x ${target}"
  fi
}

newest_mtime() {
  local max_ts=0 p file ts
  for p in "$@"; do
    [[ -e "${p}" ]] || continue
    while IFS= read -r -d '' file; do
      case "${file}" in
        */target/*|*/.git/*|*/.idea/*|*/.vscode/*) continue ;;
      esac
      ts="$(stat -f %m "${file}" 2>/dev/null || stat -c %Y "${file}" 2>/dev/null || echo 0)"
      if (( ts > max_ts )); then
        max_ts="${ts}"
      fi
    done < <(find "${p}" -type f -print0 2>/dev/null)
  done
  printf '%s\n' "${max_ts}"
}

needs_build() {
  if [[ "${FORCE_BUILD}" == "1" ]]; then
    printf 'forced via --build / FORCE_BUILD=1\n'
    return 0
  fi

  local installed_jar="${M2_REPO}/com/festivaltap/deploy-jdk/${FT_VERSION}/deploy-jdk-${FT_VERSION}.jar"
  if [[ ! -f "${installed_jar}" ]]; then
    printf 'missing %s\n' "${installed_jar}"
    return 0
  fi

  local src_ts jar_ts
  src_ts="$(newest_mtime "${POM_PATH}" "${DEPLOY_JDK_DIR}/src")"
  jar_ts="$(stat -f %m "${installed_jar}" 2>/dev/null || stat -c %Y "${installed_jar}" 2>/dev/null || echo 0)"

  if (( src_ts > jar_ts )); then
    printf 'sources or pom.xml newer than installed JAR\n'
    return 0
  fi

  return 1
}

ensure_built() {
  local reason
  if reason="$(needs_build)"; then
    log "Building & installing deploy-jdk (${reason})..."
    mvn -f "${POM_PATH}" -DskipTests -DskipAcceptance=true install
  else
    log "Artifact is up to date — skipping build."
  fi
}

probe_url() {
  local url="$1"
  local code
  code="$(curl -s -o /dev/null -w '%{http_code}' --max-time 2 "${url}" 2>/dev/null || true)"
  [[ "${code}" =~ ^[234][0-9]{2}$ ]]
}

find_ready_base_url() {
  local candidate_port="$1"
  local base="http://${HOST}:${candidate_port}/api/v1"
  if probe_url "${base}/dispenser" || probe_url "${base}/health" || probe_url "http://${HOST}:${candidate_port}/health"; then
    ACTIVE_PORT="${candidate_port}"
    printf '%s\n' "${base}"
    return 0
  fi
  return 1
}

wait_for_server() {
  local deadline=$((SECONDS + TIMEOUT_SEC))
  local resolved_url=""

  while (( SECONDS < deadline )); do
    if [[ -n "${SERVER_PID}" ]] && ! kill -0 "${SERVER_PID}" 2>/dev/null; then
      fail "Server process exited before becoming ready."
    fi

    if resolved_url="$(find_ready_base_url "${PORT}")"; then
      BASE_URL="${resolved_url}"
      return 0
    fi
    if [[ "${PORT}" != "8080" ]] && resolved_url="$(find_ready_base_url "8080")"; then
      log "Server bound to port 8080 (default); using port 8080."
      BASE_URL="${resolved_url}"
      return 0
    fi

    sleep 0.25
  done

  fail "Timed out after ${TIMEOUT_SEC}s waiting for server on port ${PORT} (or 8080)."
}

[[ -d "${ACCEPTANCE_BACK_DIR}" ]] || fail "Directory not found: ${ACCEPTANCE_BACK_DIR}"
[[ -f "${POM_PATH}" ]] || fail "POM not found: ${POM_PATH}"

if [[ -n "${BASE_URL:-}" ]] && probe_url "${BASE_URL}/dispenser"; then
  log "Server already ready at ${BASE_URL} — reusing it."
elif [[ "${REUSE_SERVER}" == "1" ]] && resolved_existing="$(find_ready_base_url "${PORT}" || true)" && [[ -n "${resolved_existing}" ]]; then
  BASE_URL="${resolved_existing}"
  log "Server already ready at ${BASE_URL} — reusing it."
else
  ensure_built
  ensure_executable "${SCRIPT_DIR}/run-jdk-app.sh"
  : > "${SERVER_LOG}"
  log "Starting pure-JDK server (target port ${PORT}, FT_VERSION=${FT_VERSION})..."
  FT_VERSION="${FT_VERSION}" PERSISTENCE_VERSION="${PERSISTENCE_VERSION}" ENGINE_VERSION="${ENGINE_VERSION}" \
    PORT="${PORT}" SERVER_PORT="${PORT}" APP_PORT="${PORT}" \
    "${SCRIPT_DIR}/run-jdk-app.sh" "${PORT}" >"${SERVER_LOG}" 2>&1 &
  SERVER_PID=$!
  STARTED_BY_US=1
  wait_for_server
  log "Server ready at ${BASE_URL}."
fi

export BASE_URL PORT="${ACTIVE_PORT}"

shopt -s nullglob
tests=("${ACCEPTANCE_BACK_DIR}"/test-us-*.sh)
shopt -u nullglob

(( ${#tests[@]} > 0 )) || fail "No test-us-*.sh scripts found in ${ACCEPTANCE_BACK_DIR}."

ran_any=0
for test_script in "${tests[@]}"; do
  base_name="$(basename "${test_script}")"
  if [[ "${base_name}" == "test-us-06-07-authentication.sh" ]]; then
    log "Skipping ${base_name} (access tests deferred)"
    continue
  fi
  ran_any=1
  log "Running ${base_name}..."
  /usr/bin/env bash "${test_script}"
done

(( ran_any > 0 )) || fail "All test-us-*.sh scripts were skipped."
log "All selected acceptance checks passed."