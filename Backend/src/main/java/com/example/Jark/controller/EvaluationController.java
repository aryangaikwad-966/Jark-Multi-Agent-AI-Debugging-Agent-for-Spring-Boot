package com.example.Jark.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.Jark.agent.evaluation.AgentEvaluationReport;
import com.example.Jark.agent.evaluation.BenchmarkComparisonReport;
import com.example.Jark.agent.evaluation.BenchmarkComparisonService;
import com.example.Jark.dto.ApiResponse;
import com.example.Jark.evaluation.remediation.RemediationBenchmarkRunner;
import com.example.Jark.evaluation.remediation.RemediationEvaluationReport;
import com.example.Jark.security.AuthenticatedUser;
import com.example.Jark.service.RepositoryAccessService;
import com.example.Jark.service.rag.evaluation.AblationStudyReport;
import com.example.Jark.service.rag.evaluation.RetrievalEvaluationReport;

/**
 * Read-only evaluation reports computed from benchmark runs and persisted
 * execution evidence.
 *
 * <p>Every benchmark endpoint runs live against the repository: the agent
 * benchmark needs Ollama (or the configured models) and an ingested
 * repository, the retrieval endpoints need an indexed repository. See
 * {@code Docs/benchmark-runbook.md} for the exact run procedure. A run that
 * cannot reach its models still returns a report — its cases record the
 * failure as false negatives — so read the report, not just the status code.
 */
@RestController
@RequestMapping("/api/v1/repositories/{repositoryId}/evaluations")
public class EvaluationController {

    private final RepositoryAccessService repositoryAccessService;
    private final RemediationBenchmarkRunner remediationBenchmarkRunner;
    private final BenchmarkComparisonService benchmarkComparisonService;

    public EvaluationController(RepositoryAccessService repositoryAccessService,
            RemediationBenchmarkRunner remediationBenchmarkRunner,
            BenchmarkComparisonService benchmarkComparisonService) {
        this.repositoryAccessService = repositoryAccessService;
        this.remediationBenchmarkRunner = remediationBenchmarkRunner;
        this.benchmarkComparisonService = benchmarkComparisonService;
    }

    /**
     * Remediation quality metrics for the repository: fix success, verification
     * pass, regression, repair, rollback, patch correctness, and scope compliance.
     */
    @GetMapping("/remediation")
    public ResponseEntity<ApiResponse<?>> remediationReport(
            @PathVariable Long repositoryId,
            @RequestParam(defaultValue = "json") String format,
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser) {
        repositoryAccessService.requireOwnedRepository(repositoryId, authenticatedUser);
        RemediationEvaluationReport report = remediationBenchmarkRunner.runForRepository(repositoryId);
        if ("markdown".equalsIgnoreCase(format)) {
            return ResponseEntity.ok(ApiResponse.success(report.toMarkdown()));
        }
        return ResponseEntity.ok(ApiResponse.success(report));
    }

    /**
     * Agent benchmark for the repository: the runnable scenarios of
     * {@code evaluation/benchmark/multillm-scenarios.json} investigated under the LLM
     * configuration the backend booted with (single-model when the multi-model
     * stage is off, multi-model + reviewer otherwise). The two
     * insufficient-evidence scenarios are skipped — the report does not
     * include them. Use {@code /comparison} for both configurations in one run.
     */
    @GetMapping("/agent")
    public ResponseEntity<ApiResponse<?>> agentReport(
            @PathVariable Long repositoryId,
            @RequestParam(defaultValue = "json") String format,
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser) {
        repositoryAccessService.requireOwnedRepository(repositoryId, authenticatedUser);
        AgentEvaluationReport report = benchmarkComparisonService.runAgentBenchmark(repositoryId);
        if ("markdown".equalsIgnoreCase(format)) {
            return ResponseEntity.ok(ApiResponse.success(report.toMarkdown()));
        }
        return ResponseEntity.ok(ApiResponse.success(report));
    }

    /**
     * Retrieval benchmark for the repository: recall/precision/NDCG at k for
     * the full 4-channel hybrid, on cases derived from the repository's
     * indexed chunks. Indexes the repository first.
     */
    @GetMapping("/retrieval")
    public ResponseEntity<ApiResponse<?>> retrievalReport(
            @PathVariable Long repositoryId,
            @RequestParam(defaultValue = "5") int k,
            @RequestParam(defaultValue = "json") String format,
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser) {
        repositoryAccessService.requireOwnedRepository(repositoryId, authenticatedUser);
        RetrievalEvaluationReport report = benchmarkComparisonService.runRetrievalBenchmark(repositoryId, k);
        if ("markdown".equalsIgnoreCase(format)) {
            return ResponseEntity.ok(ApiResponse.success(report.toMarkdown()));
        }
        return ResponseEntity.ok(ApiResponse.success(report));
    }

    /**
     * Retrieval ablation for the repository: BM25 lexical-only baseline vs the
     * full 4-channel hybrid, on the same cases. Positive deltas favour full RAG.
     */
    @GetMapping("/ablation")
    public ResponseEntity<ApiResponse<?>> ablationReport(
            @PathVariable Long repositoryId,
            @RequestParam(defaultValue = "5") int k,
            @RequestParam(defaultValue = "json") String format,
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser) {
        repositoryAccessService.requireOwnedRepository(repositoryId, authenticatedUser);
        AblationStudyReport report = benchmarkComparisonService.runRetrievalAblation(repositoryId, k);
        if ("markdown".equalsIgnoreCase(format)) {
            return ResponseEntity.ok(ApiResponse.success(report.toMarkdown()));
        }
        return ResponseEntity.ok(ApiResponse.success(report));
    }

    /**
     * Full comparison for the repository in one run: agent benchmark under
     * single-model and under multi-model + reviewer, retrieval benchmark,
     * retrieval ablation, and remediation metrics — plus the environment the
     * numbers were measured in. Long-running: one agent-benchmark pass per
     * LLM configuration over the 15 runnable scenarios. Do not run it
     * concurrently with live investigations: it temporarily flips the shared
     * LLM configuration and restores it afterwards.
     */
    @GetMapping("/comparison")
    public ResponseEntity<ApiResponse<?>> comparisonReport(
            @PathVariable Long repositoryId,
            @RequestParam(defaultValue = "5") int k,
            @RequestParam(defaultValue = "json") String format,
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser) {
        repositoryAccessService.requireOwnedRepository(repositoryId, authenticatedUser);
        BenchmarkComparisonReport report = benchmarkComparisonService.runComparison(repositoryId, k);
        if ("markdown".equalsIgnoreCase(format)) {
            return ResponseEntity.ok(ApiResponse.success(report.toMarkdown()));
        }
        return ResponseEntity.ok(ApiResponse.success(report));
    }
}
