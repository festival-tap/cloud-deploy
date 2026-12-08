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

PORT="${1:-8080}"
BUILD_FLAG="${2:-}"

if [[ "${1:-}" == "--build" ]]; then
  PORT="${2:-8080}"
  BUILD_FLAG="--build"
fi

M2_REPO="${M2_REPO:-$HOME/.m2/repository}"
FT_VERSION="${FT_VERSION:-1.0.0}"

if [[ "$BUILD_FLAG" == "--build" ]]; then
  echo "Building and installing deploy-jdk..."
  (cd "$PROJECT_ROOT" && mvn install -DskipTests)
fi

SUGARCOAT_JAR="$(find "$M2_REPO/com/sugarcoatlabs" -name "*.jar" ! -name "*-tests.jar" 2>/dev/null | head -n 1)"

MODULE_JARS=(
  "$M2_REPO/com/festivaltap/deploy-jdk/$FT_VERSION/deploy-jdk-$FT_VERSION.jar"
  "$M2_REPO/com/festivaltap/ports/$FT_VERSION/ports-$FT_VERSION.jar"
  "$M2_REPO/com/festivaltap/core/$FT_VERSION/core-$FT_VERSION.jar"
  "$M2_REPO/com/festivaltap/persistence-jdk/$FT_VERSION/persistence-jdk-$FT_VERSION.jar"
  "$M2_REPO/com/festivaltap/api-contract/$FT_VERSION/api-contract-$FT_VERSION.jar"
  "$M2_REPO/com/festivaltap/ingress-jdk/$FT_VERSION/ingress-jdk-$FT_VERSION.jar"
  "$SUGARCOAT_JAR"
)

for jar in "${MODULE_JARS[@]}"; do
  if [[ -z "$jar" || ! -f "$jar" ]]; then
    echo "Error: Required module JAR not found: ${jar:-com.sugarcoatlabs.persistence}" >&2
    exit 1
  fi
done

MODULE_PATH="$(IFS=:; echo "${MODULE_JARS[*]}")"

echo "Starting com.festivaltap.deploy.jdk on port $PORT..."
exec java \
  --module-path "$MODULE_PATH" \
  -m com.festivaltap.deploy.jdk/com.festivaltap.deploy.jdk.impl.app.JdkAppStarter \
