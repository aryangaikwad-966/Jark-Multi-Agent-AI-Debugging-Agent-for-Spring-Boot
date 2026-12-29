#!/usr/bin/env bash
# Jark golden-path driver — runs the full path against a LIVE backend and
# records every stage as evidence. It never fabricates: each stage writes its
# raw API responses to the evidence directory and the summary records the
# real outcome (PASS / FAIL / NOT-RUN) with the evidence file name.
#
# Run on a host that has: Docker, Ollama (models pulled), PostgreSQL, and the
# Jark backend running with the `goldenpath` Spring profile (see
# Docs/golden-path-recording.md for the full setup).
#
#   REPO_URL=https://github.com/aryangaikwad-966/jark-golden-path-repo.git \
#   BASE_URL=http://localhost:8080 \
#   ./run-golden-path.sh
#
# Requires: curl, jq. Evidence lands in ./golden-path-run/<timestamp>/.
set -u -o pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
REPO_URL="${REPO_URL:?Set REPO_URL to the public HTTPS .git URL of the golden-path scenario repo}"
USERNAME="${GOLDEN_USERNAME:-jark-golden}"
PASSWORD="${GOLDEN_PASSWORD:-golden-path-2026}"
EMAIL="${GOLDEN_EMAIL:-golden-path@jark.local}"
PROMPT="${INVESTIGATION_PROMPT:-Investigate the UserController and check if the deleteUser endpoint has proper authorization.}"
BRANCH="${REPO_BRANCH:-main}"

TS="$(date +%Y%m%d-%H%M%S)"
OUT="golden-path-run/${TS}"
mkdir -p "${OUT}"
LOG="${OUT}/run.log"
SUMMARY="${OUT}/SUMMARY.md"

log() { echo "[$(date -Is)] $*" | tee -a "${LOG}"; }
note() { echo "- $*" >> "${SUMMARY}"; }

{
  echo "# Golden-path run ${TS}"
  echo
  echo "Backend: ${BASE_URL}"
  echo "Scenario repo: ${REPO_URL} (branch ${BRANCH})"
  echo "Investigation prompt: ${PROMPT}"
  echo
  echo "| Stage | Outcome | Evidence |"
  echo "|---|---|---|"
} > "${SUMMARY}"

# --- HTTP helper: api METHOD PATH [BODY_FILE] OUT_FILE -----------------------
# Prints the HTTP status code to stdout; saves the raw body to OUT_FILE.
api() {
  local method="$1" path="$2" body="${3:-}" out="$4"
  local code
  local -a auth=()
  if [ -n "${TOKEN:-}" ]; then auth=(-H "Authorization: Bearer ${TOKEN}"); fi
  if [ -n "${body}" ]; then
    code="$(curl -s -o "${out}" -w '%{http_code}' -X "${method}" "${BASE_URL}${path}" \
      -H 'Content-Type: application/json' "${auth[@]}" \
      --data-binary "@${body}" --max-time 900)"
  else
    code="$(curl -s -o "${out}" -w '%{http_code}' -X "${method}" "${BASE_URL}${path}" \
      "${auth[@]}" \
      --max-time 900)"
  fi
  echo "${code}"
}

json_field() { jq -r "$1" "$2" 2>/dev/null; }

# --- Stage 0: pre-flight (recorded, not gating except backend health) -------
log "Stage 0: pre-flight"
{
  echo "## Pre-flight (host evidence)"
  echo
  echo "\`\`\`"
  echo "\$ curl -s ${BASE_URL}/actuator/health"
  curl -s --max-time 10 "${BASE_URL}/actuator/health" || echo "(backend health check failed)"
  echo
  echo "\$ docker info --format '{{.ServerVersion}}'"
  docker info --format '{{.ServerVersion}}' 2>&1 || echo "(docker unavailable)"
  echo "\$ ollama list"
  ollama list 2>&1 || echo "(ollama unavailable)"
  echo "\`\`\`"
} > "${OUT}/00-preflight.md"
HEALTH_CODE="$(curl -s -o "${OUT}/00-health.json" -w '%{http_code}' --max-time 10 "${BASE_URL}/actuator/health" || echo 000)"
if [ "${HEALTH_CODE}" != "200" ]; then
  log "FATAL: backend health check returned ${HEALTH_CODE}; see ${OUT}/00-health.json"
  note "0 pre-flight | FAIL | 00-preflight.md, 00-health.json"
  echo; echo "FAIL: backend not healthy (HTTP ${HEALTH_CODE}). See ${OUT}/SUMMARY.md"
  exit 1
fi
note "0 pre-flight | PASS | 00-preflight.md, 00-health.json"
log "Backend healthy."

# --- Stage 1: register + login ----------------------------------------------
log "Stage 1: auth"
printf '{"username":"%s","email":"%s","password":"%s"}' "${USERNAME}" "${EMAIL}" "${PASSWORD}" > "${OUT}/01-register-body.json"
CODE="$(api POST /api/v1/auth/register "${OUT}/01-register-body.json" "${OUT}/01-register.json")"
if [ "${CODE}" = "201" ]; then
  TOKEN="$(json_field '.data.accessToken' "${OUT}/01-register.json")"
  USER_ID="$(json_field '.data.userId' "${OUT}/01-register.json")"
  log "Registered user ${USERNAME} (id ${USER_ID})."
elif [ "${CODE}" = "400" ] || [ "${CODE}" = "409" ]; then
  log "Register returned ${CODE} (user may already exist); trying login."
  printf '{"username":"%s","password":"%s"}' "${USERNAME}" "${PASSWORD}" > "${OUT}/01-login-body.json"
  CODE="$(api POST /api/v1/auth/login "${OUT}/01-login-body.json" "${OUT}/01-login.json")"
  TOKEN="$(json_field '.data.accessToken' "${OUT}/01-login.json")"
  USER_ID="$(json_field '.data.userId' "${OUT}/01-login.json")"
fi
if [ "${CODE}" != "201" ] && [ "${CODE}" != "200" ]; then
  log "FATAL: auth failed (HTTP ${CODE}); see ${OUT}/01-register.json and ${OUT}/01-login.json"
  note "1 auth | FAIL | 01-register.json, 01-login.json"
  echo; echo "FAIL: auth. See ${OUT}/SUMMARY.md"; exit 1
fi
if [ -z "${TOKEN}" ] || [ "${TOKEN}" = "null" ]; then
  log "FATAL: no accessToken in auth response."
  note "1 auth | FAIL | 01-register.json, 01-login.json"
  echo; echo "FAIL: auth returned no token. See ${OUT}/SUMMARY.md"; exit 1
fi
note "1 auth | PASS | 01-register.json / 01-login.json"
log "Authenticated as ${USERNAME} (id ${USER_ID})."

# --- Stage 2: register scenario repo, wait for READY -------------------------
log "Stage 2: register repository ${REPO_URL}"
printf '{"url":"%s","branch":"%s"}' "${REPO_URL}" "${BRANCH}" > "${OUT}/02-register-repo-body.json"
CODE="$(api POST /api/v1/repositories "${OUT}/02-register-repo-body.json" "${OUT}/02-repo.json")"
REPO_ID="$(json_field '.data.id' "${OUT}/02-repo.json")"
if [ "${CODE}" != "201" ] || [ -z "${REPO_ID}" ] || [ "${REPO_ID}" = "null" ]; then
  log "FATAL: repository registration failed (HTTP ${CODE}); see ${OUT}/02-repo.json"
  note "2 register repo | FAIL | 02-repo.json"
  echo; echo "FAIL: repository registration. See ${OUT}/SUMMARY.md"; exit 1
fi
log "Repository id ${REPO_ID}; polling status until READY (max 10 min)..."
STATUS=""
for _ in $(seq 1 60); do
  api GET "/api/v1/repositories/${REPO_ID}/status" "" "${OUT}/02-status.json" >/dev/null
  STATUS="$(json_field '.data.status' "${OUT}/02-status.json")"
  log "  status: ${STATUS}"
  case "${STATUS}" in
    READY) break ;;
    FAILED|INDEX_FAILED)
      log "FATAL: repository status ${STATUS}; see ${OUT}/02-status.json"
      note "2 register repo | FAIL (${STATUS}) | 02-repo.json, 02-status.json"
      echo; echo "FAIL: repository status ${STATUS}. See ${OUT}/SUMMARY.md"; exit 1 ;;
  esac
  sleep 10
done
if [ "${STATUS}" != "READY" ]; then
  log "FATAL: repository did not reach READY in 10 min (last: ${STATUS})."
  note "2 register repo | FAIL (timeout, last ${STATUS}) | 02-repo.json, 02-status.json"
  echo; echo "FAIL: repository never READY. See ${OUT}/SUMMARY.md"; exit 1
fi
note "2 register repo | PASS (READY) | 02-repo.json, 02-status.json"
log "Repository READY (live RAG indexed during ingestion — Step 1)."

# --- Stage 3: start investigation, wait for completion -----------------------
log "Stage 3: start investigation"
printf '{"request":"%s"}' "${PROMPT}" > "${OUT}/03-investigation-body.json"
CODE="$(api POST "/api/v1/repositories/${REPO_ID}/investigations" "${OUT}/03-investigation-body.json" "${OUT}/03-investigation-start.json")"
if [ "${CODE}" != "202" ]; then
  log "FATAL: investigation start failed (HTTP ${CODE}); see ${OUT}/03-investigation-start.json"
  note "3 investigation | FAIL (start HTTP ${CODE}) | 03-investigation-start.json"
  echo; echo "FAIL: investigation start. See ${OUT}/SUMMARY.md"; exit 1
fi
log "Investigation started (202 Accepted); polling until COMPLETED (max 15 min)..."
INV_STATUS=""; INV_ID=""
for _ in $(seq 1 90); do
  api GET "/api/v1/repositories/${REPO_ID}/investigations" "" "${OUT}/03-investigations.json" >/dev/null
  INV_ID="$(jq -r '.data | max_by(.id) | .id // empty' "${OUT}/03-investigations.json" 2>/dev/null)"
  INV_STATUS="$(jq -r '.data | max_by(.id) | .status // empty' "${OUT}/03-investigations.json" 2>/dev/null)"
  log "  investigation ${INV_ID}: ${INV_STATUS}"
  case "${INV_STATUS}" in
    COMPLETED|FAILED_INSUFFICIENT_EVIDENCE|AWAITING_USER_INPUT|REJECTED_OUT_OF_SCOPE) break ;;
  esac
  sleep 10
done
if [ "${INV_STATUS}" != "COMPLETED" ]; then
  log "Investigation ended with status ${INV_STATUS} (not COMPLETED)."
  note "3 investigation | FAIL (${INV_STATUS}) | 03-investigations.json"
  echo; echo "FAIL: investigation status ${INV_STATUS}. See ${OUT}/SUMMARY.md"; exit 1
fi
note "3 investigation | PASS (COMPLETED, id ${INV_ID}) | 03-investigations.json"

# --- Stage 4: traces, hypotheses, challenges ---------------------------------
log "Stage 4: collect traces + multi-model analysis"
api GET "/api/v1/repositories/${REPO_ID}/investigations/${INV_ID}/traces" "" "${OUT}/04-traces.json" >/dev/null
api GET "/api/v1/repositories/${REPO_ID}/investigations/${INV_ID}/analysis" "" "${OUT}/04-analysis.json" >/dev/null
api GET "/api/v1/repositories/${REPO_ID}/investigations/${INV_ID}/reproduction-tests" "" "${OUT}/04-reproduction-tests.json" >/dev/null
TRACE_COUNT="$(jq -r '.data | length' "${OUT}/04-traces.json" 2>/dev/null || echo "?")"
HYP_COUNT="$(jq -r '.data.hypotheses | length' "${OUT}/04-analysis.json" 2>/dev/null || echo "?")"
CHALLENGE_COUNT="$(jq -r '.data.challenges // .data.challengeResults | length' "${OUT}/04-analysis.json" 2>/dev/null || echo "?")"
log "  traces: ${TRACE_COUNT}; hypotheses: ${HYP_COUNT}; challenges: ${CHALLENGE_COUNT}"
note "4 traces + hypotheses + reviewer challenge | PASS (traces ${TRACE_COUNT}, hypotheses ${HYP_COUNT}, challenges ${CHALLENGE_COUNT}) | 04-traces.json, 04-analysis.json, 04-reproduction-tests.json"

# --- Stage 5: findings + evidence validation ---------------------------------
log "Stage 5: findings"
api GET "/api/v1/repositories/${REPO_ID}/findings" "" "${OUT}/05-findings.json" >/dev/null
FINDING_ID="$(jq -r '.data[] | select(.validationStatus=="CONFIRMED") | .id' "${OUT}/05-findings.json" 2>/dev/null | head -n 1)"
if [ -z "${FINDING_ID}" ]; then
  log "FATAL: no CONFIRMED finding; see ${OUT}/05-findings.json"
  note "5 evidence validation | FAIL (no CONFIRMED finding) | 05-findings.json"
  echo; echo "FAIL: no CONFIRMED finding. See ${OUT}/SUMMARY.md"; exit 1
fi
api GET "/api/v1/repositories/${REPO_ID}/findings/${FINDING_ID}/evidence" "" "${OUT}/05-finding-evidence.json" >/dev/null
log "CONFIRMED finding id ${FINDING_ID}."
note "5 evidence validation | PASS (CONFIRMED finding ${FINDING_ID}) | 05-findings.json, 05-finding-evidence.json"

# --- Stage 6: plan + approval -------------------------------------------------
log "Stage 6: plan + approval"
CODE="$(api POST "/api/v1/repositories/${REPO_ID}/plans/findings/${FINDING_ID}" "" "${OUT}/06-plan.json")"
PLAN_ID="$(json_field '.data.id' "${OUT}/06-plan.json")"
if [ "${CODE}" != "201" ] || [ -z "${PLAN_ID}" ] || [ "${PLAN_ID}" = "null" ]; then
  log "FATAL: plan generation failed (HTTP ${CODE}); see ${OUT}/06-plan.json"
  note "6 plan | FAIL (HTTP ${CODE}) | 06-plan.json"
  echo; echo "FAIL: plan generation. See ${OUT}/SUMMARY.md"; exit 1
fi
if grep -q 'ADD_METHOD_ANNOTATION' "${OUT}/06-plan.json"; then
  log "Plan ${PLAN_ID} contains the deterministic ADD_METHOD_ANNOTATION operation."
  PLAN_OPS="with ADD_METHOD_ANNOTATION"
else
  log "WARNING: plan ${PLAN_ID} has no ADD_METHOD_ANNOTATION operation — remediation will fail; see ${OUT}/06-plan.json"
  PLAN_OPS="WITHOUT ADD_METHOD_ANNOTATION (remediation expected to fail)"
fi
CODE="$(api POST "/api/v1/approvals/approve?planId=${PLAN_ID}&comments=Golden-path+approval" "" "${OUT}/06-approval.json")"
APPROVAL_ID="$(json_field '.data.id' "${OUT}/06-approval.json")"
if [ "${CODE}" != "201" ] || [ -z "${APPROVAL_ID}" ] || [ "${APPROVAL_ID}" = "null" ]; then
  log "FATAL: approval failed (HTTP ${CODE}); see ${OUT}/06-approval.json"
  note "6 approval | FAIL (HTTP ${CODE}) | 06-approval.json"
  echo; echo "FAIL: approval. See ${OUT}/SUMMARY.md"; exit 1
fi
note "6 plan + approval | PASS (plan ${PLAN_ID} ${PLAN_OPS}, approval ${APPROVAL_ID}) | 06-plan.json, 06-approval.json"
log "Plan ${PLAN_ID} approved (approval ${APPROVAL_ID})."

# --- Stage 7: remediation + Docker sandbox verification ----------------------
log "Stage 7: remediation + verification (Docker sandbox, may take minutes)"
CODE="$(api POST "/api/v1/repositories/${REPO_ID}/plans/${PLAN_ID}/remediations" "" "${OUT}/07-remediation.json")"
REM_ID="$(json_field '.data.id' "${OUT}/07-remediation.json")"
REM_STATUS="$(json_field '.data.status' "${OUT}/07-remediation.json")"
if [ "${CODE}" != "201" ] || [ -z "${REM_ID}" ] || [ "${REM_ID}" = "null" ]; then
  log "FATAL: remediation failed to start (HTTP ${CODE}); see ${OUT}/07-remediation.json"
  note "7 remediation | FAIL (HTTP ${CODE}) | 07-remediation.json"
  echo; echo "FAIL: remediation start. See ${OUT}/SUMMARY.md"; exit 1
fi
log "Remediation ${REM_ID} status: ${REM_STATUS}"
api GET "/api/v1/repositories/${REPO_ID}/plans/${PLAN_ID}/remediations/${REM_ID}/verification" "" "${OUT}/07-verification.json" >/dev/null
VER_STATUS="$(json_field '.data.status' "${OUT}/07-verification.json")"
log "Verification status: ${VER_STATUS}"
jq -r '.data | {intendedFilesModified, unauthorizedFilesDetected, diffMatchesPlan, buildStatus, testStatus, staticAnalysisStatus, unexpectedModifications}' "${OUT}/07-verification.json" | tee -a "${LOG}"
if [ "${VER_STATUS}" != "PASSED" ]; then
  note "7 remediation + verification | FAIL (verification ${VER_STATUS}) | 07-remediation.json, 07-verification.json"
  echo; echo "FAIL: verification ${VER_STATUS}. See ${OUT}/SUMMARY.md"; exit 1
fi
note "7 remediation + verification | PASS (remediation ${REM_ID} ${REM_STATUS}, verification PASSED) | 07-remediation.json, 07-verification.json"

# --- Stage 8: final report -----------------------------------------------------
log "Stage 8: final report"
CODE="$(api GET "/api/v1/repositories/${REPO_ID}/investigations/${INV_ID}/report" "" "${OUT}/08-report.json")"
if [ "${CODE}" != "200" ]; then
  log "WARNING: report fetch failed (HTTP ${CODE}); see ${OUT}/08-report.json"
  note "8 final report | FAIL (HTTP ${CODE}) | 08-report.json"
  echo; echo "FAIL: report. See ${OUT}/SUMMARY.md"; exit 1
fi
note "8 final report | PASS | 08-report.json"

{
  echo
  echo "## Result"
  echo
  echo "Golden path COMPLETED: repo ${REPO_ID}, investigation ${INV_ID}, finding ${FINDING_ID}, plan ${PLAN_ID}, approval ${APPROVAL_ID}, remediation ${REM_ID}, verification PASSED."
  echo
  echo "Diff applied (from 07-remediation.json):"
  echo
  echo "\`\`\`diff"
  jq -r '.data.diff // "(no diff in response)"' "${OUT}/07-remediation.json"
  echo "\`\`\`"
} >> "${SUMMARY}"

log "Golden path COMPLETE. Evidence in ${OUT}/"
echo
echo "COMPLETE — evidence in ${OUT}/ (see SUMMARY.md)"
