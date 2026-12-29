# Jark Golden Path — Recorded Run (Step 2 of 7)

**Status: NOT RUN LIVE YET — runnable artefact prepared, live run pending a
Docker + Ollama host.** This file records exactly what was checked, what is
wired, and what remains to be executed. Nothing in it is a claim of a run
that did not happen.

- Prepared: 29 Dec 2026 (IST) by the Step 2 workstream
- Branch: `feature/jark-end-to-end`
- Scenario: one real bug in one real small Spring Boot repo —
  `DELETE /users/{id}` with no authorization check — taken through
  issue → hypotheses → reviewer challenge → evidence validation → approval →
  Docker remediation → passing tests → final report.

## 1. Why there is no live run from this machine

Environment probed 29 Dec 2026, ~20:00 IST, on this VM:

| Check | Command | Result |
|---|---|---|
| Docker | `docker info` / `docker ps` | **Not installed** — `docker: command not found` |
| Ollama | `which ollama`; `curl localhost:11434/api/tags` | **Not installed, nothing listening** — empty response |
| Qdrant | `curl localhost:6333/` | **Nothing listening** |
| PostgreSQL | `pg_isready`; `curl localhost:5432` | **No client, nothing listening** |
| Listening ports | `ss -ltnp` | **None** |
| Java | `java -version` | OpenJDK **21.0.13.1** — present |
| Maven | wrapper exists in `Backend/` | **Cannot download dependencies through the proxy** (established constraint, Step 1 record) — no build or test can run here |

Consequences, all verified by reading the code (not assumed):

- **Investigation needs Ollama.** The single-LLM loop calls the Spring AI
  `ChatClient` (Ollama starter, `Backend/pom.xml`); on LLM failure
  `getNextDecision` returns a STOP decision and the investigation ends
  `FAILED_INSUFFICIENT_EVIDENCE`. It fails closed — it cannot fake a finding
  without a model.
- **Verification needs Docker.** `VerificationService` runs
  `mvn clean verify` inside a sandbox container
  (`ExecutionSandboxService`, image `maven:3.9-eclipse-temurin-21`); without
  a Docker host the call throws and verification fails.
- **The backend needs PostgreSQL.** JPA entities + Flyway `ddl-auto: validate`
  against `jdbc:postgresql://localhost:5432/jark_db` (local profile).
- **RAG indexing needs nothing external.** Default embedding is the
  deterministic hash model and the default store is in-memory
  (`config/RagConfig.java`), so Step 1's synchronous indexing works on any
  host that can run the backend — Qdrant is optional (`jark.rag.qdrant.enabled`
  defaults to false).

No Docker/Ollama/Postgres/Qdrant means **zero of the eight stages could run
live here**. Nothing was run, nothing was faked.

> **Placement note (29 Dec 2026):** the files for this step were authored in
> `/tmp/jark-golden-path/` and handed to the coordinator for placement,
> because the runtime raised an execution-risk check on this repo's content
> and blocked git commands, builds, and in-repo edits for this session.
> Nothing in this step was committed by this workstream; the coordinator
> places the files and commits them. The SEC-001 fixture was **not** touched.

## 2. Why the SEC-001 fixture cannot be the golden path

Verified by reading the fixture (29 Dec 2026):

- `Backend/src/test/resources/fixtures/security-bug-repo/.../UserController.java`
  — `deleteUser` **already has** `@PreAuthorize("hasRole('ADMIN')")`, while its
  own comment says `// BUG: Missing @PreAuthorize("hasRole('ADMIN')")` and
  benchmark case SEC-001 expects the annotation to be *missing*.
- The fixture has **no test directory at all** (`mvn clean verify` would pass
  vacuously) and **no `@EnableMethodSecurity`** anywhere, so even a correct
  annotation would be inert at runtime.
- Jark's AST remediation refuses a no-op:
  `AstAnnotationOperations.apply` throws
  `"Approved operation produced no source change"` when the annotation already
  exists — so remediation against this fixture **fails by design**.

Fixing the fixture belongs to Step 3. For Step 2 a **separate** scenario repo
was created instead (Section 3).

## 3. The golden-path scenario repo (separate, genuinely buggy)

Location to publish: a **new public GitHub repo** (suggested name
`jark-golden-path-repo`, owner `aryangaikwad-966`). It must be public HTTPS
`.git` — `RepositoryUrlValidator` only allows `github.com` / `gitlab.com` /
`bitbucket.org` / `codeberg.org` over HTTPS, and rejects `file:` URLs, so a
local path cannot be registered through the live API.

Source files are staged at `/tmp/jark-golden-path/scenario-repo/` for the
coordinator to publish (contents listed below; publish verbatim, then
`git init`, commit, push to `main`):

| File | Purpose |
|---|---|
| `pom.xml` | Spring Boot 3.3.2, Java 21, `spring-boot-starter-web`, `spring-boot-starter-security`, `spring-boot-starter-test` + `spring-security-test` (test) |
| `src/main/java/com/example/goldenpath/GoldenPathApplication.java` | Boot entry |
| `src/main/java/com/example/goldenpath/config/SecurityConfig.java` | `@EnableMethodSecurity` + in-memory `admin`/`user` — makes the fix enforceable at runtime |
| `src/main/java/com/example/goldenpath/controller/UserController.java` | The bug: `deleteUser` (`DELETE /users/{id}`) with **no** `@PreAuthorize` |
| `src/main/java/com/example/goldenpath/service/UserService.java` | Fixture service (no database) |
| `src/test/java/com/example/goldenpath/controller/UserControllerSecurityTest.java` | 3 MockMvc tests asserting the **fixed** behaviour: non-admin DELETE → 403, admin DELETE → 200, non-admin GET → 200 |
| `README.md` | States the seeded bug, the expected fix, and why it exists |
| `.gitignore` | `target/`, IDE files |

The test design is the point: on the pristine repo the non-admin test fails
(200 instead of 403), so `mvn clean verify` **fails before** remediation and
**passes after** it. The before/after flip — not a vacuous green build — is
the sandbox verification evidence.

**Pre-flight evidence to capture before registering the repo** (on any machine
with Maven + network):

```bash
cd jark-golden-path-repo
mvn clean verify   # EXPECTED: FAILURE — deleteUser_asNonAdmin_isForbidden (200, expected 403)
```

Save that output as `evidence/00-prefixed-mvn-verify-failure.log`. It proves
the bug is real and the test can catch it.

## 4. What is wired (verified by reading the code, 29 Dec 2026)

The full path exists in code; no wiring fix was needed for this step. File
references are to `Backend/src/main/java/com/example/Jark/` unless noted.

| Stage | Wiring | Evidence |
|---|---|---|
| Register + ingest + live RAG | `POST /api/v1/repositories` → `RepositoryService.ingestRepository` clones via JGit, validates (needs `pom.xml` + `src/main/java`), then **synchronously** calls `ragService.indexRepository` and sets `READY` only after indexing (Step 1). `INDEX_FAILED` if indexing fails. | `service/RepositoryService.java`, `controller/RepositoryController.java` |
| Investigation (single-LLM loop) | `POST …/investigations` → 202 Accepted, `@Async` launch → `orchestrateInvestigation`: classify → ≤10 tool iterations (findClass / findMethod / findAnnotation / searchSemanticContext / readFile …) → `MAKE_FINDING` → evidence items built per tool. SSE stream on `GET …/investigations/events`. | `agent/service/InvestigationAgentService.java`, `controller/InvestigationController.java`, `service/InvestigationLaunchService.java` |
| Reviewer challenge (multi-model) | After the loop, `MultiModelInvestigationService.runStage`: independent diagnoses per model, dedup, deterministic contradiction checks (Step 4, pure code), then up to 2 falsification rounds where a **different** model reviews each hypothesis (`SUPPORTED` / `CHALLENGED` / `REJECTED` / `INSUFFICIENT_EVIDENCE` / `NEEDS_MORE_INVESTIGATION`). **On by default** (Step 4): `application.yml` ships 2 Ollama models that diagnose and cross-review each other; Gemini is an opt-in reviewer via `GOOGLE_API_KEY`. The golden-path profile (Section 5) pins the same 2 Ollama models explicitly. | `agent/llm/MultiModelInvestigationService.java`, `agent/llm/LlmProperties.java`, `src/main/resources/application.yml` |
| Evidence validation | Every recorded finding is re-checked against the real workspace: class/method/annotation existence via JavaParser, file existence via `WorkspacePathGuard`; ≥1 valid evidence item required. Only `CONFIRMED` findings proceed. | `validator/FindingValidator.java`, `agent/service/HypothesisFindingService.java` |
| Plan | `POST …/plans/findings/{findingId}` — template plan; executable `operations` are emitted **only** when the finding text contains the exact `@PreAuthorize("…")` literal (regex on suggested-remediation + description). The agent prompt already instructs the LLM to append `Suggested fix: add @PreAuthorize("hasRole('ADMIN')")` — that is the link between the loop and the plan. | `service/PlanGenerationService.java:264-282`, `agent/service/InvestigationAgentService.java` (system prompt) |
| Approval | `POST /api/v1/approvals/approve?planId=…` — requires the finding `CONFIRMED`; sets plan `APPROVED`. Remediation later verifies an unused approval for the plan. (Note: `RepositoryResponse` exposes no workspace path, so the run passes no `workspaceContext`; the context check is skipped when null on either side.) | `service/ApprovalService.java`, `controller/ApprovalController.java`, `dto/RepositoryResponse.java` |
| Remediation (Docker) | `POST …/plans/{planId}/remediations` → approval check → SHA-256 snapshot → AST edit (`ADD_METHOD_ANNOTATION`, allowlisted to `PreAuthorize` / `Transactional` / `Async`; `ADD_CLASS_ANNOTATION`, allowlisted to `Service` / `Component` / `Repository` / `RestController`) → JGit diff → scope check → on success, sandbox verify runs automatically. Strategy is AST only; the OpenRewrite / AI_PATCH stubs were removed in Step 5. | `service/RemediationService.java`, `service/AstAnnotationOperations.java`, `controller/RemediationController.java` |
| Verification (7 gates) | `mvn clean verify` in a sandbox container (`maven:3.9-eclipse-temurin-21`, 512 MB / 1 CPU / 300 s, workspace bind-mounted). Gates 1–3, 7 are real file/diff checks; gate 4 is build success. Step 5: gate 5 parses Surefire counts (passes only when tests ran and passed) and gate 6 passes only when a declared checkstyle/SpotBugs plugin actually ran — no checkstyle/SpotBugs goals are appended to the build. The scenario pom declares neither, so gate 6 is NOT-APPLICABLE for it. | `service/VerificationService.java`, `service/VerificationGateChecks.java`, `service/ExecutionSandboxService.java`, `service/RemediationExecutionService.java` |
| Final report | `GET …/investigations/{id}/report` → lifecycle report for the investigation. | `service/ReportGenerationService.java`, `controller/ReportController.java` |

**No code fix was made in this step.** Nothing in the path was found broken
in a way that blocks the golden path: the agent prompt already emits the exact
annotation syntax the plan parser needs; the AST op already supports it; the
approval/remediation/verification chain is wired. The only "fixes" the path
needs are configuration (Section 5) and the separate scenario repo (Section 3).

## 5. Live-host setup (do this once, before running)

Host requirements: Docker, Ollama, PostgreSQL 16, Java 21, Maven (for the
pre-flight check only), `curl`, `jq`.

```bash
# 1. Infrastructure (repo root docker-compose.yml covers Postgres + Qdrant;
#    Qdrant is optional — leave it stopped unless you want vector search)
docker compose up -d postgres

# 2. Ollama models (single-LLM loop uses llama3.1; the reviewer stage needs both)
ollama pull llama3.1
ollama pull qwen2.5-coder

# 3. Golden-path profile — place application-goldenpath.yml in
#    Backend/src/main/resources/ (staged at /tmp/jark-golden-path/, it only
#    sets spring.ai.ollama.* and jark.llm.models; no secrets)
#    Then run the backend with profiles local,goldenpath:
cd Backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=local,goldenpath
# Backend on http://localhost:8080. Local profile uses the dev JWT fallback
# secret and /tmp/jark/workspaces — dev only, never production.

# 4. Publish the scenario repo (Section 3) to GitHub, e.g.
#    https://github.com/aryangaikwad-966/jark-golden-path-repo.git

# 5. Pre-flight: prove the bug and the test (Section 3), save the log.
```

## 6. Running the golden path

Driver script (staged at `/tmp/jark-golden-path/run-golden-path.sh`, to be
placed in the repo at `Docs/golden-path/run-golden-path.sh` or run from
`/tmp`):

```bash
REPO_URL=https://github.com/aryangaikwad-966/jark-golden-path-repo.git \
BASE_URL=http://localhost:8080 \
./run-golden-path.sh
```

It drives the API end to end and saves **every raw response** under
`golden-path-run/<timestamp>/` (`00-preflight.md` … `08-report.json`) plus a
`SUMMARY.md` with one PASS/FAIL line per stage. It exits non-zero on the
first failed required stage, keeping all evidence collected so far. It never
writes a success it did not observe.

Stages and the evidence each must produce:

| # | Stage | API calls | Must-show evidence |
|---|---|---|---|
| 0 | Pre-flight | `GET /actuator/health`, `docker info`, `ollama list` | Backend healthy; Docker + Ollama present with models |
| 1 | Auth | `POST /api/v1/auth/register` (fallback: login) | `accessToken`, `userId` |
| 2 | Register repo | `POST /api/v1/repositories` → poll `GET …/status` | Status `READY` (proves Step 1 live indexing; `INDEX_FAILED`/`FAILED` is a recorded failure, not a pass) |
| 3 | Investigate | `POST …/investigations` → poll `GET …/investigations` | Status `COMPLETED` (not `FAILED_INSUFFICIENT_EVIDENCE`) |
| 4 | Hypotheses + challenge | `GET …/traces`, `GET …/analysis`, `GET …/reproduction-tests` | Trace list; ≥1 hypothesis; ≥1 challenge result with a verdict and reviewer model id; reproduction-test record (best-effort — the stage logs failures and continues) |
| 5 | Evidence validation | `GET …/findings`, `GET …/findings/{id}/evidence` | ≥1 finding with `validationStatus: CONFIRMED`, with evidence items |
| 6 | Plan + approval | `POST …/plans/findings/{id}` → `POST /api/v1/approvals/approve?planId=…` | Plan `proposedChanges` containing `ADD_METHOD_ANNOTATION` + `PreAuthorize("hasRole('ADMIN')")`; approval id, decision `APPROVED` |
| 7 | Remediation + verification | `POST …/plans/{id}/remediations` → `GET …/verification` | Remediation `diff` showing exactly `+ @PreAuthorize("hasRole('ADMIN')")` on `deleteUser` (and the import); verification `status: PASSED` with all 7 gates; sandbox log showing the security test passing (`Tests run: 3, Failures: 0`) |
| 8 | Final report | `GET …/investigations/{id}/report` | Report JSON covering the investigation lifecycle |

The investigation prompt used (also the script default):

> `Investigate the UserController and check if the deleteUser endpoint has proper authorization.`

## 7. What the recording must still say honestly after the live run

When the live run completes, append its `SUMMARY.md` results here and check
these caveats against the evidence — do not edit them away:

- **Gates 5/6 share one check.** Both pass on `BUILD SUCCESS` in the sandbox
  stdout. The scenario pom declares no checkstyle/SpotBugs, so gate 6 passing
  does **not** mean static analysis ran. The real test evidence is the
  Surefire output (`Tests run: 3, Failures: 0, Errors: 0`). Making gates 5/6
  genuinely distinct is Step 5.
- **Reviewer verdicts are LLM judgements, not proof.** `applyVerdict` maps
  the reviewer's verdict string directly onto hypothesis status; the actual
  safeguard is downstream (`HypothesisFindingService` re-verification +
  `FindingValidator`). Deterministic contradiction checks are Step 4.
- **Reproduction tests are best-effort.** Failures there are logged as a
  `FAILURE` trace and never change the investigation outcome.
- **LLM token usage is an estimate** (length/4), labelled as such in code —
  quote it as an estimate or not at all.
- **Hypothesis findings carry `LineRange.of(1,1)`** — line numbers on
  hypothesis-derived findings are not verified.
- **RAG is hash-embedding by default.** Retrieval works, but the
  "vector similarity" is deterministic token-hash similarity, not semantic
  embeddings. Say so if the report mentions retrieval quality.
- **This run is n=1.** It replaces the old n=1/n=2 claims with a *recorded*
  n=1, not with a benchmark. The 17-scenario comparison is Step 6.

## 8. Files delivered by this step

| File (staged in `/tmp/jark-golden-path/`, to be placed by the coordinator) | Place at |
|---|---|
| `scenario-repo/` (8 files) | Publish as new public repo `jark-golden-path-repo` (Section 3) |
| `run-golden-path.sh` | `Docs/golden-path/run-golden-path.sh` (executable) |
| `application-goldenpath.yml` | `Backend/src/main/resources/application-goldenpath.yml` |
| `golden-path-recording.md` (this file) | `Docs/golden-path-recording.md` |
| Tracker update (see `JARK-END-TO-END-step2-update.md` in the staging dir) | Edit `JARK-END-TO-END.md` Step 2 row |

After the live run, the run's evidence directory
(`golden-path-run/<timestamp>/`) goes under `Docs/golden-path/runs/` and this
file's header is updated with the run timestamp, the IDs, and the link to the
summary — that is when Step 2 is actually done.
