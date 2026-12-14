#!/usr/bin/env bash
# =============================================================================
# Launch the pure-JDK Festival Tap backend assembly (JdkAppStarter)
# =============================================================================
# Usage:
#   chmod +x scripts/run-jdk-app.sh
#   ./scripts/run-jdk-app.sh [PORT] [--build]
#
# Examples:
#   ./scripts/run-jdk-app.sh              # Starts on port 8080
#   ./scripts/run-jdk-app.sh 9090         # Starts on port 9090
#   ./scripts/run-jdk-app.sh 8080 --build # Runs mvn install -DskipTests first
#   ./scripts/run-jdk-app.sh --build 9090 # Builds first, then starts on port 9090
# =============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
DEPLOY_JDK_DIR="$PROJECT_ROOT/deploy-jdk"
POM_PATH="$DEPLOY_JDK_DIR/pom.xml"

PORT="${1:-${APP_PORT:-8080}}"
BUILD_FLAG="${2:-}"

if [[ "${1:-}" == "--build" ]]; then
  PORT="${2:-${APP_PORT:-8080}}"
  BUILD_FLAG="--build"
fi

M2_REPO="${M2_REPO:-$HOME/.m2/repository}"
FT_VERSION="${FT_VERSION:-1.1.0}"
PERSISTENCE_VERSION="${PERSISTENCE_VERSION:-1.0.0}"
ENGINE_VERSION="${ENGINE_VERSION:-1.0.0}"

if [[ "$BUILD_FLAG" == "--build" ]]; then
  echo "Building and installing deploy-jdk (${FT_VERSION})..."
  mvn -f "$POM_PATH" install -DskipTests -DskipAcceptance=true
fi

ENGINE_JAR="$M2_REPO/com/sugarcoatlabs/persistence-engines-core/$ENGINE_VERSION/persistence-engines-core-$ENGINE_VERSION.jar"

MODULE_JARS=(
  "$M2_REPO/com/festivaltap/deploy-jdk/$FT_VERSION/deploy-jdk-$FT_VERSION.jar"
  "$M2_REPO/com/festivaltap/ports/$FT_VERSION/ports-$FT_VERSION.jar"
  "$M2_REPO/com/festivaltap/core/$FT_VERSION/core-$FT_VERSION.jar"
  "$M2_REPO/com/festivaltap/persistence-jdk/$PERSISTENCE_VERSION/persistence-jdk-$PERSISTENCE_VERSION.jar"
  "$M2_REPO/com/festivaltap/api-contract/$FT_VERSION/api-contract-$FT_VERSION.jar"
  "$M2_REPO/com/festivaltap/ingress-jdk/$FT_VERSION/ingress-jdk-$FT_VERSION.jar"
  "$ENGINE_JAR"
)

for jar in "${MODULE_JARS[@]}"; do
  if [[ -z "$jar" || ! -f "$jar" ]]; then
    echo "Error: Required module JAR not found: ${jar:-com.sugarcoatlabs:persistence-engines-core}" >&2
    exit 1
  fi
done

MODULE_PATH="$(IFS=:; echo "${MODULE_JARS[*]}")"

echo "Starting com.festivaltap.deploy.jdk (${FT_VERSION}) on port $PORT..."
export APP_PORT="$PORT"
exec java \
  --module-path "$MODULE_PATH" \
  -m com.festivaltap.deploy.jdk/com.festivaltap.deploy.jdk.impl.app.JdkAppStarter \
  "$PORT"