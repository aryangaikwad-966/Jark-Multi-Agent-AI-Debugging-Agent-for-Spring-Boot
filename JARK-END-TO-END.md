# JARK End-to-End Implementation — Progress Tracker

Branch: `feature/jark-end-to-end` (from `main` @ `90aaeb30ae`, 23 Dec 2026)
Go-ahead: Aryan, 29 Dec 2026. Scope: all 7 roadmap steps + UI rebuild. **Cloud/AWS deployment stays OUT of scope.**

## Roadmap (frozen order)
| # | Step | Status | Evidence |
|---|------|--------|----------|
| 0 | Access verified (GitHub App can write to this repo) | Done 29 Dec 2026 | Branch created from main; probe push below |
| 1 | Connect live RAG — call `indexRepository` during ingestion | Done 29 Dec 2026 | Local commit `86af15d`; sync indexing in `ingestRepository`, `INDEX_FAILED` status on failure; 3 new tests; CI must verify (Maven blocked locally) |
| 2 | One golden path, recorded end to end | Runnable artefact prepared 29 Dec 2026 — live run pending a Docker + Ollama host | Recording: `Docs/golden-path-recording.md`; driver: `Docs/golden-path/run-golden-path.sh`; profile: `Backend/src/main/resources/application-goldenpath.yml`. No live run yet: this VM has no Docker, Ollama, Postgres or Qdrant (see recording §1). No code fix needed — path verified wired by reading the code. SEC-001 fixture untouched (its fix belongs to Step 3). BLOCKER: scenario repo not yet published — GitHub App cannot create repos (403 on create_repository); Aryan must create public `jark-golden-path-repo` + install the Muse App on it, then Muse pushes the files from `~/workspace/github/jark-golden-path-repo/`. |
| 3 | Tests green and honest (Testcontainers, unskip 7 AST tests, fix SEC-001 fixture, replace MCP/sandbox placeholders) | Done 29 Dec 2026 (local commit, CI must verify — Maven blocked locally) | DB tests: `application-test.yml` already used Testcontainers JDBC (`jdbc:tc:postgresql:16`); added `@RequiresDocker` condition (new `testutil/` package) so `UserRepositoryTest` (5), `AgentBenchmarkIntegrationTest` (1) and un-disabled `JarkApplicationTests.contextLoads` skip instead of failing where Docker is absent. 7 `FindingValidatorTest` AST tests un-skipped (Mockito-on-Java-25 claim was stale: CI and this machine run Java 21, Mockito 5 inline maker mocks `AstAnalysisService` fine) with real stubbed-AST assertions. Placeholders replaced with real tests: `McpServerConfigTest` 12 trivial → 14 real (built server, `listTools()` schemas, auth-gate error call); `ExecutionSandboxServiceTest` 5 placeholders → 21 real (mocked `DockerClient`: limits parsing, exit codes, timeout, lifecycle); `AgentBenchmarkRunnerTest` 1 placeholder + 1 weak → 5 real (TP/FP/FN + P/R/F1 aggregation, empty dataset); `EvidenceEngineTest` weak JSON test → real Jackson round-trip + `recordFinding` service test (10 tests). SEC-001 fixture: `@PreAuthorize` removed from `deleteUser` (was contradicting its own BUG comment and the benchmark case); nothing depended on the annotation being present. Still open (not Step 3): `Evidence.isValid()`/`FindingValidator` DEPENDENCY dead branch, verification gates 5/6, docs contradictions. |
| 4 | Multi-model execution — Gemini, 2 diagnosis + 1 reviewer, deterministic contradiction checks | Not started | |
| 5 | Remediation + verification — one more real fix type or cut stubs; gates 5/6 genuinely distinct | Not started | |
| 6 | Benchmark — 17-scenario dataset, single vs multi vs ablation, published numbers | Not started | |
| 7 | Frontend + docs — workflow-rail bug, source-code viewer, org/model settings UI, resolve doc contradictions | Not started | |
| + | UI rebuild — every screen mapped 100% to a real backend endpoint + real DB state; no mock data, no fabricated progress | Not started | |

## Rules
- Frozen stack: Java 21, Spring Boot 3, Spring AI, React 19 + TypeScript + Vite, Qdrant, JavaParser/JGit/JGraphT, MCP, PostgreSQL + Flyway, Python + DeepEval (evaluation only). No new frameworks/agents/microservices. No AWS work.
- Smallest correct change per step. Preserve working components. Add meaningful tests.
- Local Maven cannot download dependencies (proxy) — CI is the verification. Never claim local test passes.
- Never push directly to `main`. Aryan opens PRs himself.
- Definition of done (minus AWS): live RAG returns real code, golden path recorded, tests green, benchmark numbers published, frontend/backend/DB mapped 100%.
