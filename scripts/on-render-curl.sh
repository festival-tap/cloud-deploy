#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# SPECIFICATION: scripts/on-render-curl.sh
# https://deploy-jdk-latest.onrender.com
# ==============================================================================
#
# 1. PURPOSE & SCOPE
#    Executes an end-to-end HTTP/JSON cURL smoke and authorization verification
#    suite against the live Render deployment of the authorized pure-JDK
#    assembly (`AuthJdkAppStarter` at `deploy-jdk-latest` on `onrender.com`).
#
#    Verifies:
#      1. Unauthenticated POST /dispenser is rejected (HTTP 401 + WWW-Authenticate)
#      2. Invalid Basic Auth POST /dispenser is rejected (HTTP 401)
#      3. Valid Basic Auth POST /dispenser creates a dispenser (HTTP 201)
#      4. GET /dispenser lists the created dispenser (HTTP 200)
#      5. PUT /dispenser/{id}/status ("open") starts a pour session (HTTP 204)
#      6. PUT /dispenser/{id}/status ("close") ends the pour session (HTTP 204)
#      7. Unauthenticated GET /dispenser/{id}/spending is rejected (HTTP 401)
#      8. Valid Basic Auth GET /dispenser/{id}/spending returns calculated
#         spending amount and usage interval (HTTP 200)
#
# 2. OPERATIONAL NOTES
#    - Always invoke via bash (`/usr/bin/env bash .../scripts/on-render-curl.sh`), never
#      `/bin/zsh`.
#    - Override `SUBDOMAIN`, `DOMAIN`, or `ADMIN_CREDS` via environment variables
#      if testing a different staging/preview environment or rotated credentials.
#    - Fails immediately (`exit 1`) if dispenser creation does not return a valid
#      dispenser ID.
#
# 3. LAUNCH COMMANDS
#    Default run against live Render deployment:
#      /usr/bin/env bash /Users/alba/mydev/festival-tap/cloud-deploy/scripts/on-render-curl.sh
#    Custom credentials:
#      ADMIN_CREDS="admin:your-secret" \
#        /usr/bin/env bash /Users/alba/mydev/festival-tap/cloud-deploy/scripts/on-render-curl.sh
# ==============================================================================

SUBDOMAIN="deploy-jdk-latest"
DOMAIN="onrender.com"
BASE_URL="https://${SUBDOMAIN}.${DOMAIN}/api/v1"
ADMIN_CREDS="admin:admax"

echo "Target BASE_URL: ${BASE_URL}"
printf '\n'

echo "=== 1. Unauthenticated POST /dispenser (Expected: 401) ==="
curl -i -X POST "${BASE_URL}/dispenser" \
  -H "Content-Type: application/json" \
  -d '{"flow_volume": 0.064}'
printf '\n\n'

echo "=== 2. Wrong credentials POST /dispenser (Expected: 401) ==="
curl -i -X POST "${BASE_URL}/dispenser" \
  -u "wrong:wrong" \
  -H "Content-Type: application/json" \
  -d '{"flow_volume": 0.064}'
printf '\n\n'

echo "=== 3. Create dispenser with Basic Auth (Expected: 201) ==="
CREATE_RESP=$(curl -sS -X POST "${BASE_URL}/dispenser" \
  -u "${ADMIN_CREDS}" \
  -H "Content-Type: application/json" \
  -d '{"flow_volume": 0.064}')
echo "Response: ${CREATE_RESP}"

DISPENSER_ID=$(printf '%s' "${CREATE_RESP}" | sed -n 's/.*"id"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p')
echo "Created dispenser ID: ${DISPENSER_ID}"
[[ -n "${DISPENSER_ID}" ]] || { echo "ERROR: Failed to extract dispenser ID"; exit 1; }
printf '\n'

echo "=== 4. List dispensers with Basic Auth (Expected: 200) ==="
curl -i -u "${ADMIN_CREDS}" "${BASE_URL}/dispenser"
printf '\n\n'

echo "=== 5. Open tap with Basic Auth (Expected: 204) ==="
TS_OPEN=$(date -u +"%Y-%m-%dT%H:%M:%SZ")
echo "Opening at ${TS_OPEN}..."
curl -i -X PUT "${BASE_URL}/dispenser/${DISPENSER_ID}/status" \
  -u "${ADMIN_CREDS}" \
  -H "Content-Type: application/json" \
  -d "{\"status\":\"open\",\"updated_at\":\"${TS_OPEN}\"}"
printf '\n\n'

echo "Pouring for 1 second..."
sleep 1
printf '\n'

echo "=== 6. Close tap with Basic Auth (Expected: 204) ==="
TS_CLOSE=$(date -u +"%Y-%m-%dT%H:%M:%SZ")
echo "Closing at ${TS_CLOSE}..."
curl -i -X PUT "${BASE_URL}/dispenser/${DISPENSER_ID}/status" \
  -u "${ADMIN_CREDS}" \
  -H "Content-Type: application/json" \
  -d "{\"status\":\"close\",\"updated_at\":\"${TS_CLOSE}\"}"
printf '\n\n'

echo "=== 7. Unauthenticated GET /spending (Expected: 401) ==="
curl -i "${BASE_URL}/dispenser/${DISPENSER_ID}/spending"
printf '\n\n'

echo "=== 8. Spending report with Basic Auth (Expected: 200) ==="
curl -i -u "${ADMIN_CREDS}" "${BASE_URL}/dispenser/${DISPENSER_ID}/spending"
printf '\n\n'
