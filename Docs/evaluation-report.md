# Jark — Final Evaluation Report (VXC-260)

This report defines how Jark's two capabilities — **Investigation** and **Remediation** — are
measured independently, how to execute each evaluation suite, and where the latest results live.
The two metric families are deliberately kept separate: a good investigation does not imply a
good remediation and vice versa.

---

## 1. Investigation Metrics

Measured by `AgentBenchmarkRunner` (`com.example.Jark.agent.evaluation`) against
`AgentBenchmarkDataset` cases, and by `RetrievalEvaluationService`
(`com.example.Jark.service.rag.evaluation`) for retrieval quality.

| Metric | Definition | Source |
| --- | --- | --- |
| Finding Precision | TP / (TP + FP) | `AgentEvaluationMetrics.precision` |
| Finding Recall | TP / (TP + FN) | `AgentEvaluationMetrics.recall` |
| F1 Score | 2·P·R / (P + R) | `AgentEvaluationMetrics.f1Score` |
| Evidence Validity | Cases containing all expected evidence fields / total cases | `evidenceValidityRate` |
| Tool-call efficiency | Mean `TOOL_CALL` traces per successful investigation | `averageToolCalls` |
| Investigation Success Rate | COMPLETED investigations / total cases | `investigationSuccessRate` |
| Trace Quality | Mean persisted `AgentTrace` records per case + trace completeness rate (cases with ≥1 DECISION and ≥1 TOOL_CALL step) | `averageTraceCount`, `traceQualityRate` |
| Retrieval quality (supporting) | Recall@K, Precision@K, MRR, NDCG@K, context relevance, token efficiency | `RetrievalEvaluationReport` |

Outcome classification (TP/FP/FN) is deterministic: a case is a TP when the investigation
completes and the produced finding matches the expected finding; FP when it completes with a
non-matching finding; FN when it fails or produces nothing.

### How to run

```bash
cd Backend
# Agent benchmark (requires PostgreSQL via Testcontainers, Ollama LLM, indexed fixture repo)
./mvnw test -Dtest=AgentBenchmarkIntegrationTest -Dspring.profiles.active=test

# Retrieval benchmark + ablation (CI job: rag-evaluation)
./mvnw test -Dtest=RetrievalEvaluationServiceTest,RetrievalBenchmarkDatasetTest,RetrievalBenchmarkRunnerTest,AblationStudyServiceTest,LexicalOnlyRagServiceTest -Dspring.profiles.active=test

# Dataset <-> fixture consistency (CI job: agent-evaluation; no Spring, DB or LLM)
./mvnw test -Dtest=MultiLlmScenarioDatasetTest,BenchmarkComparisonServiceTest -Dspring.profiles.active=test
```

Live reports for a repository (requires the backend running; the fixture
repository must be ingested first — see `Docs/benchmark-runbook.md`):

```bash
# Agent benchmark under the boot-time LLM configuration
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8080/api/v1/repositories/{repositoryId}/evaluations/agent"
# Retrieval benchmark (k=5 default)
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8080/api/v1/repositories/{repositoryId}/evaluations/retrieval?k=5"
# Retrieval ablation (lexical-only baseline vs full hybrid)
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8080/api/v1/repositories/{repositoryId}/evaluations/ablation?k=5"
# Full comparison: single-model vs multi-model + reviewer, retrieval,
# ablation, remediation, and the run environment — in one report
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8080/api/v1/repositories/{repositoryId}/evaluations/comparison?format=markdown"
```

All four endpoints accept `?format=markdown` for the markdown report.
Reports are emitted as markdown via `AgentEvaluationReport.toMarkdown()`,
`RetrievalEvaluationReport`, `AblationStudyReport.toMarkdown()`,
`RemediationEvaluationReport.toMarkdown()`, and
`BenchmarkComparisonReport.toMarkdown()` for the combined run.

---

## 2. Remediation Metrics

Measured by `RemediationBenchmarkRunner` (`com.example.Jark.evaluation.remediation`) from
persisted `Remediation` and `VerificationResult` rows — no LLM required, so results reflect
real execution evidence only.

| Metric | Definition |
| --- | --- |
| Fix Success Rate | Remediations reaching `COMPLETED` / total remediations |
| Verification Pass Rate | Latest verification `PASSED` / remediations with verification |
| Regression Rate | Latest verification `FAILED` / remediations with verification (patch made things worse) |
| Repair Success Rate | Verifications that PASSED after ≥1 repair attempt / total repair attempts |
| Rollback Rate | Remediations ending `ROLLED_BACK` / total remediations |
| Patch Correctness | `PASSED` verification with `diffMatchesPlan` ∧ `intendedFilesModified` ∧ ¬`unexpectedModifications` / verified remediations |
| Scope Compliance | `withinScope` ∧ no unauthorized/unexpected file modifications / total remediations |

Rates are `null` (rendered `n/a`) when their denominator is zero — the report never fabricates
values for suites that did not run.

### How to run

```bash
cd Backend
# Unit-level verification of the metric computation
./mvnw test -Dtest=RemediationBenchmarkRunnerTest

# Live report for a repository (requires the backend running with real remediation data)
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8080/api/v1/repositories/{repositoryId}/evaluations/remediation"
# Markdown variant:
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8080/api/v1/repositories/{repositoryId}/evaluations/remediation?format=markdown"
```

`GET /api/v1/repositories/{repositoryId}/evaluations/remediation` returns the full
`RemediationEvaluationReport` (aggregate metrics + per-remediation case detail) and is protected
by the same repository-ownership checks as the rest of the API.

---

## 3. Environment Requirements for Live Runs

| Dependency | Needed for |
| --- | --- |
| Docker | Testcontainers PostgreSQL (test profile), remediation sandbox execution |
| Ollama (local LLM) | Investigation agent decisions; the default benchmark models are `llama3.1` and `qwen2.5-coder` |
| Qdrant (optional) | Semantic retrieval leg of RAG |
| Fixture repositories | `Backend/src/test/resources/fixtures/security-bug-repo` and demo repos. The fixture is not published to GitHub and registration only accepts HTTPS Git URLs, so for a benchmark run it is seeded directly (see `Docs/benchmark-runbook.md` §4). |

The remediation evaluation runner itself needs only the application database — it reads
persisted remediation/verification rows.

## 4. Results

Results are produced per-run and emitted as markdown by each runner; they are not checked into
the repository because they depend on the environment and dataset version. CI executes the
unit-level metric tests on every build, and the `rag-evaluation` / `agent-evaluation` jobs run
the deterministic portions of the suites on pull requests.

**No measured benchmark numbers exist yet.** The harness is wired (Step 6)
and the run is documented in `Docs/benchmark-runbook.md`, but no comparison
run has been executed on a live host — the only measured evidence in the repo
is still the audit's n=1 investigation case and n=2 remediation cases.
Nothing in this report may be read as a measured result until a run is
recorded.

To capture a release-quality snapshot before tagging:

1. Start Docker, Ollama, and the backend (`SPRING_PROFILES_ACTIVE=local`).
2. Ingest and index the evaluation fixture repositories.
3. Run the investigation benchmark cases and the remediation flows (VXC-250 E2E flows cover
   the UI path; the runners cover the metric path).
4. Record `AgentEvaluationReport.toMarkdown()`, `RetrievalEvaluationReport`, and
   `RemediationEvaluationReport.toMarkdown()` outputs in the release notes — or, preferably,
   the single combined `BenchmarkComparisonReport.toMarkdown()` from
   `GET /api/v1/repositories/{id}/evaluations/comparison`.

---

## 5. Multi-LLM vs Single-Model Comparison (VXC multi-model stage)

The multi-LLM stage (`jark.llm.*`) adds independent diagnosis generation and cross-model
falsification within the coordinated investigation pipeline. To compare honestly:

**Baseline (single model):** leave `jark.llm.models` empty — the stage is skipped and only
the existing agent loop runs.

**Multi-model:** configure two or more models, e.g.:

```yaml
jark:
  llm:
    models:
      - id: model-a
        provider: ollama
        model: llama3.1
        roles: [diagnosis, review]
      - id: model-b
        provider: ollama
        model: qwen2.5-coder
        roles: [diagnosis, review]
```

**Benchmark dataset:** `Backend/src/main/resources/evaluation/benchmark/multillm-scenarios.json`
(v2) — 17 Spring Boot scenarios including misleading symptoms, plausible-but-wrong fixes,
multi-defect cases, and two cases where abstention (`INSUFFICIENT_EVIDENCE`) is the
correct outcome. 15 scenarios are runnable: each is backed by real code in
`Backend/src/test/resources/fixtures/security-bug-repo` (named in the scenario's
`fixtureFiles`; `MultiLlmScenarioDatasetTest` enforces the match). The 2 abstention
scenarios reference no fixture code by design and are skipped by the agent runner —
they are judged from the investigation analysis, not scored as TP/FP/FN.

**Metrics to compare (per scenario, averaged over runs):**

- Root-cause accuracy (diagnosis matches `expectedRootCause` or an acceptable alternative)
- False-positive rate (hypotheses later REJECTED by falsification or evidence checks)
- Incorrect-diagnosis rejection rate (reviewer correctly rejects wrong confident diagnoses)
- Abstention quality (insufficient-evidence cases correctly abstain)
- Investigation latency and total model calls (`model_executions` table)

**How to run:** one run produces both configurations plus the ablation and
the remediation metrics — `GET /api/v1/repositories/{id}/evaluations/comparison`
(see `Docs/benchmark-runbook.md` for the exact procedure, including seeding
the fixture repository, which is not published to GitHub). The comparison
service runs the agent benchmark first with the multi-model stage switched
off and then with the configured models diagnosing and cross-reviewing, runs
the retrieval benchmark and the lexical-only-vs-full ablation, and appends
the remediation metrics and the run environment (models, embedding, store)
to a single `BenchmarkComparisonReport`. A reviewer-off agent configuration
is not offered: `falsify()` falls back to the diagnosis models as reviewers
when no review-role model exists, so it cannot be expressed by configuration
alone. Do not report superiority claims without measured runs on both configurations.
