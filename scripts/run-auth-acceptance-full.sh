#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# SPECIFICATION: scripts/run-auth-acceptance-full.sh
# ==============================================================================
#
# 1. PURPOSE & SCOPE
#    Runs the COMPLETE acceptance suite (all `test-us-*.sh` scripts in
#    `${USER_STORIES_DIR}/acceptance-back`, including `test-us-06-07-authentication.sh`
#    and all domain/cURL workflows) against the authorized pure-JDK assembly
#    (`AuthJdkAppStarter`, version 1.1.0).
#
# 2. LAUNCH COMMANDS
#    Default run (auto-builds if needed, starts/stops AuthJdkAppStarter):
#      /usr/bin/env bash /Users/alba/mydev/festival-tap/cloud-deploy/scripts/run-auth-acceptance-full.sh
#    Force rebuild & custom credentials:
#      ADMIN_USER=admin ADMIN_PASS=admax \
#        /usr/bin/env bash /Users/alba/mydev/festival-tap/cloud-deploy/scripts/run-auth-acceptance-full.sh --build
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
REUSE_SERVER="${REUSE_SERVER:-0}"

HOST="${HOST:-127.0.0.1}"
PORT="${PORT:-18082}"
ADMIN_USER="${ADMIN_USER:-admin}"
ADMIN_PASS="${ADMIN_PASS:-admax}"
FORCE_BUILD="${FORCE_BUILD:-0}"
TIMEOUT_SEC="${TIMEOUT_SEC:-45}"
SERVER_LOG="/tmp/festival-tap-auth-full-${PORT}.log"

SERVER_PID=""
STARTED_BY_US=0
ACTIVE_PORT="${PORT}"

log() {
  printf '[run-auth-full] %s\n' "$*"
}

fail() {
  printf '[run-auth-full] ERROR: %s\n' "$*" >&2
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
    log "Stopping authorized server (PID ${SERVER_PID})..."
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
      fail "Authorized server process exited before becoming ready."
    fi

    if resolved_url="$(find_ready_base_url "${PORT}")"; then
      BASE_URL="${resolved_url}"
      return 0
    fi

    sleep 0.25
  done

  fail "Timed out after ${TIMEOUT_SEC}s waiting for authorized server on port ${PORT}."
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
  ensure_executable "${SCRIPT_DIR}/run-auth-jdk-app.sh"
  : > "${SERVER_LOG}"
  log "Starting authorized pure-JDK server on port ${PORT}..."
  SKIP_BUILD=true PORT="${PORT}" APP_PORT="${PORT}" ADMIN_USER="${ADMIN_USER}" ADMIN_PASS="${ADMIN_PASS}" \
    /usr/bin/env bash "${SCRIPT_DIR}/run-auth-jdk-app.sh" "${PORT}" >"${SERVER_LOG}" 2>&1 &
  SERVER_PID=$!
  STARTED_BY_US=1
  wait_for_server
  log "Authorized server ready at ${BASE_URL}."
fi

export BASE_URL PORT="${ACTIVE_PORT}" ADMIN_USER ADMIN_PASS

shopt -s nullglob
tests=("${ACCEPTANCE_BACK_DIR}"/test-us-*.sh)
shopt -u nullglob

(( ${#tests[@]} > 0 )) || fail "No test-us-*.sh scripts found in ${ACCEPTANCE_BACK_DIR}."

for test_script in "${tests[@]}"; do
  base_name="$(basename "${test_script}")"
  log "Running ${base_name}..."
  /usr/bin/env bash "${test_script}"
done

log "All ${#tests[@]} functional and authorization acceptance checks passed."