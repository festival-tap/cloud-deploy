#!/usr/bin/env bash
# Starts the authorized pure-JDK Festival Tap server (AuthJdkAppStarter) with HTTP Basic auth.
# Usage:
#   ./scripts/run-auth-jdk-app.sh [PORT]
#   ADMIN_USER=admin ADMIN_PASS=admax ./scripts/run-auth-jdk-app.sh 8080
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
MODULE_DIR="${REPO_ROOT}/deploy-jdk"
POM_FILE="${MODULE_DIR}/pom.xml"

PORT="${1:-${APP_PORT:-8080}}"
ADMIN_USER="${ADMIN_USER:-admin}"
ADMIN_PASS="${ADMIN_PASS:-admax}"
SKIP_BUILD="${SKIP_BUILD:-false}"

if [[ "${SKIP_BUILD}" != "true" ]]; then
  echo "[run-auth-jdk-app] Packaging deploy-jdk..."
  mvn -f "${POM_FILE}" package -DskipTests -DskipAcceptance=true -q
fi

APP_JAR="$(find "${MODULE_DIR}/target" -maxdepth 1 -name 'deploy-jdk-*.jar' ! -name '*-sources.jar' ! -name '*-javadoc.jar' | head -n 1)"
if [[ -z "${APP_JAR}" || ! -f "${APP_JAR}" ]]; then
  echo "[run-auth-jdk-app] ERROR: Could not find packaged deploy-jdk jar in ${MODULE_DIR}/target" >&2
  exit 1
fi

DEPS_CP="$(mvn -f "${POM_FILE}" dependency:build-classpath -DincludeScope=runtime -Dmdep.outputFile=/dev/stdout -q)"
MODULE_PATH="${APP_JAR}${DEPS_CP:+:${DEPS_CP}}"

echo "[run-auth-jdk-app] Starting AuthJdkAppStarter on port ${PORT} (ADMIN_USER=${ADMIN_USER})..."
export APP_PORT="${PORT}"
export ADMIN_USER
export ADMIN_PASS

exec java \
  --module-path "${MODULE_PATH}" \
  --module "com.festivaltap.deploy.jdk/com.festivaltap.deploy.jdk.impl.factory.AuthJdkAppStarter" \
  "${PORT}"