# Jark Benchmark Runbook — Step 6

How to produce the first real benchmark numbers for Jark: single-model vs
multi-model (+ reviewer) on the 17-scenario dataset, plus the retrieval
ablation. No run has been executed yet — the numbers in this repo are still
the audit's n=1 investigation case and n=2 remediation cases. This runbook
exists so the first measured run is reproducible and its output is
unambiguous about what ran.

## What one run produces

`GET /api/v1/repositories/{id}/evaluations/comparison` runs, for the same
dataset and repository:

| Section | What it measures |
| --- | --- |
| Agent benchmark — `single-model` | Precision / recall / F1, success rate, evidence validity, tool-call and trace stats, with the multi-model stage switched off |
| Agent benchmark — `multi-model-reviewer` | Same metrics with the configured models diagnosing and cross-reviewing each other |
| Retrieval benchmark | Recall@k / Precision@k / MRR / NDCG@k, context relevance, token efficiency for the full 4-channel hybrid |
| Retrieval ablation | BM25 lexical-only baseline vs full hybrid on the same cases; positive deltas favour full RAG |
| Remediation | Fix success, verification pass, regression, repair, rollback, patch correctness, scope compliance — from persisted execution evidence only |
| Environment | Models (id, provider, model, roles), embedding model, vector store |

Dataset: `Backend/src/main/resources/evaluation/benchmark/multillm-scenarios.json`
(v2, 17 scenarios). 15 are runnable — each is backed by real code in
`Backend/src/test/resources/fixtures/security-bug-repo` (the `fixtureFiles`
field names it; `MultiLlmScenarioDatasetTest` enforces the match). The other
2 (`insuf-01`, `insuf-02`) are abstention cases: the correct outcome is
`INSUFFICIENT_EVIDENCE` / `OUT_OF_SCOPE`, which the agent runner cannot
score (it only classifies TP/FP/FN from a produced finding), so they are
listed as skipped in the report and judged from the investigation analysis
instead. Do not count them as failures.

A reviewer-off agent configuration is **not** offered: `falsify()` falls back
to the diagnosis models as reviewers when no review-role model exists, so
setting every model to `roles: [diagnosis]` would still review. Disabling
review needs a code change (e.g. a `jark.llm.review-enabled` flag) — see
"Follow-ups".

## Prerequisites (all required for a live run)

| Dependency | Why | Check |
| --- | --- | --- |
| Docker | PostgreSQL + Qdrant | `docker --version` |
| Ollama + `llama3.1` + `qwen2.5-coder` | The two default diagnosis/review models | `ollama list` |
| Java 21 | Backend | `java -version` |
| PostgreSQL | Application database (via Docker Compose) | `docker compose ps` |
| Qdrant (optional) | Vector leg of retrieval; off by default, the run then uses the in-memory `SimpleVectorStore` + `DeterministicEmbeddingModel` | `JARK_QDRANT_ENABLED` |

The comparison endpoint temporarily flips the shared LLM configuration
(single-model run, then multi-model run) and restores it afterwards. Do not
run it concurrently with live investigations.

## Procedure

```bash
# 1. Start infrastructure (from the repo root).
docker compose up -d postgres qdrant

# 2. Start Ollama and pull the two default models (separate terminal).
ollama serve
ollama pull llama3.1
ollama pull qwen2.5-coder

# 3. Boot the backend with the default multi-model config.
cd Backend
SPRING_PROFILES_ACTIVE=local ./mvnw spring-boot:run
# Default jark.llm.models is model-a (ollama/llama3.1) + model-b
# (ollama/qwen2.5-coder), both roles [diagnosis, review]. Boot with these
# defaults: if the backend boots with the stage disabled, both agent runs
# use the same effective configuration and the comparison is meaningless
# (the report records the effective config per run, so this is visible).
```

### 4. Seed the fixture repository

The fixture is not published to GitHub, and registration only accepts HTTPS
Git URLs, so it cannot be registered through the API. Seed the row directly
(the same shape `AgentBenchmarkIntegrationTest` creates), with the absolute
path of the fixture on the benchmark host:

```sql
-- Run against the application database (jark_db by default).
-- Replace <user_id> with the id of the operator's user row and <abs path>
-- with the fixture's absolute path on this host.
INSERT INTO repositories (user_id, name, url, branch, local_path, status, created_at, updated_at)
VALUES (<user_id>, 'security-bug-repo', 'https://github.com/fixture/security-bug-repo.git',
        'main', '<abs path>/Backend/src/test/resources/fixtures/security-bug-repo',
        'READY', now(), now());
-- Note the returned id; it is {repositoryId} below.
```

Alternatively, publish the fixture directory as a GitHub repository and
register it normally (`POST /api/v1/repositories` with its HTTPS URL) — the
ingest path then clones and indexes it. Either way the benchmark needs the
repository ingested (indexed) before the agent run; the comparison endpoint
indexes it itself via the retrieval run, which runs first.

### 5. Run the comparison

```bash
# Long-running: one agent-benchmark pass per LLM configuration over the
# 15 runnable scenarios (each investigation makes LLM calls; the per-
# investigation budget is 12 model calls). Expect tens of minutes.
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8080/api/v1/repositories/{repositoryId}/evaluations/comparison?format=markdown"
```

Individual suites, for a partial run or debugging:

```bash
# Agent benchmark only, under the boot-time LLM configuration:
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8080/api/v1/repositories/{repositoryId}/evaluations/agent?format=markdown"

# Retrieval benchmark only (k=5 default):
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8080/api/v1/repositories/{repositoryId}/evaluations/retrieval?k=5&format=markdown"

# Retrieval ablation only (lexical-only baseline vs full hybrid):
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8080/api/v1/repositories/{repositoryId}/evaluations/ablation?k=5&format=markdown"

# Remediation metrics (no LLM needed; persisted evidence only):
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8080/api/v1/repositories/{repositoryId}/evaluations/remediation?format=markdown"
```

Omit `?format=markdown` for the JSON report.

### 6. Record the output

Save the markdown output as `benchmark-comparison-YYYY-MM-DD.md` and paste
or attach it in the release notes (see `Docs/evaluation-report.md` §4).
Run output is **not** committed to this repository — it depends on the
environment and dataset version. Do not edit the numbers: a case that failed
because Ollama was unreachable is recorded as a false negative in the
report, and that is the honest result of that run.

## Interpreting the report

- **Single vs multi:** compare the two agent-configuration rows (precision,
  recall, F1, success rate, evidence validity). The report's own methodology
  rule applies: do not report superiority claims without measured runs on
  both configurations — this run is that measurement.
- **Ablation:** positive deltas favour the full hybrid. A delta near zero
  means the extra channels add nothing on this fixture; a negative delta
  means they hurt.
- **Evidence validity is strict:** the runner checks each scenario's
  `keyEvidence` strings as verbatim substrings of the finding/traces, so a
  correct diagnosis phrased differently can still count as evidence-invalid.
  Read it alongside precision/recall, not instead of them.
- **Remediation rates are `n/a` (null)** when their denominator is zero —
  no remediations for the repository means no remediation numbers, not zero.

## No-live-host alternative (two boots, no config mutation)

If mutating the shared LLM configuration at runtime is unacceptable, run the
agent benchmark twice with different boots and combine the reports by hand:

```bash
# Boot 1 — single-model:
JARK_LLM_MULTI_MODEL_ENABLED=false SPRING_PROFILES_ACTIVE=local ./mvnw spring-boot:run
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8080/api/v1/repositories/{repositoryId}/evaluations/agent?format=markdown" \
  > benchmark-single-model.md

# Boot 2 — multi-model (default config), same repository id:
SPRING_PROFILES_ACTIVE=local ./mvnw spring-boot:run
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8080/api/v1/repositories/{repositoryId}/evaluations/agent?format=markdown" \
  > benchmark-multi-model.md
```

Retrieval and ablation are configuration-independent; run them once from
either boot. The combined report must still record the environment of each
boot.

## What CI does and does not do

CI runs the deterministic, LLM-free parts only: the dataset↔fixture
consistency test (`MultiLlmScenarioDatasetTest`), the comparison-service
wiring test (`BenchmarkComparisonServiceTest`, mocked runners), and the
lexical-baseline test (`LexicalOnlyRagServiceTest`), plus the existing
retrieval/agent unit tests. CI never runs a live benchmark — it has no
Ollama and no fixture ingestion — so CI passing says the harness is wired,
not that any number was measured.

## Follow-ups (not done in this step)

- **DeepEval:** no Python harness was added. DeepEval is not installed on
  the dev VM (Python 3.12 is present; `import deepeval` fails) and no
  benchmark can run there, so adding an unverifiable harness would be
  decoration. To add it on the benchmark host: `pip install deepeval`,
  build a DeepEval dataset from
  `Backend/src/main/resources/evaluation/benchmark/multillm-scenarios.json`
  (input = `problemStatement`, expected output = `expectedRootCause`), and
  evaluate the investigation outputs with DeepEval's answer-relevancy /
  faithfulness metrics. Record the DeepEval version in the report.
- **Reviewer-off ablation:** needs a real switch. `falsify()` falls back to
  diagnosis models as reviewers when no review-role model exists; add a
  `jark.llm.review-enabled` flag (or equivalent) and a third agent
  configuration in `BenchmarkComparisonService` before claiming anything
  about the reviewer's value.
- **Abstention scoring:** the two skipped scenarios need a scorer that
  recognises a correct `INSUFFICIENT_EVIDENCE` / `OUT_OF_SCOPE` outcome
  instead of the runner's TP/FP/FN classification. Until then they are
  judged manually from the investigation analysis.
- **Deterministic retrieval benchmark without a live host:** the retrieval
  path over the in-memory store with the deterministic embedding is the
  closest thing to a host-free benchmark, but the runner needs a Spring
  context and an indexed repository, so it still belongs on the live host
  (or in the integration-test job with Postgres), not on the dev VM.
