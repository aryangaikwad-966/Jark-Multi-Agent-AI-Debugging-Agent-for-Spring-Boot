package com.example.Jark.agent.evaluation;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import com.example.Jark.agent.llm.LlmProperties;
import com.example.Jark.agent.llm.LlmProperties.ModelSpec;
import com.example.Jark.entity.CodeRepository;
import com.example.Jark.evaluation.remediation.RemediationBenchmarkRunner;
import com.example.Jark.evaluation.remediation.RemediationEvaluationReport;
import com.example.Jark.exception.ResourceNotFoundException;
import com.example.Jark.repository.CodeRepositoryRepository;
import com.example.Jark.service.rag.ContextAssemblerService;
import com.example.Jark.service.rag.RagService;
import com.example.Jark.service.rag.evaluation.AblationStudyReport;
import com.example.Jark.service.rag.evaluation.AblationStudyService;
import com.example.Jark.service.rag.evaluation.LexicalOnlyRagService;
import com.example.Jark.service.rag.evaluation.RetrievalBenchmarkCase;
import com.example.Jark.service.rag.evaluation.RetrievalBenchmarkDataset;
import com.example.Jark.service.rag.evaluation.RetrievalBenchmarkRunner;
import com.example.Jark.service.rag.evaluation.RetrievalEvaluationReport;
import com.example.Jark.service.rag.retrieval.LexicalRetriever;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Runs the benchmark suites and assembles one combined comparison report.
 *
 * <p>One {@link #runComparison(Long, int)} run produces, for the same dataset
 * and repository:
 * <ul>
 *   <li>agent benchmark under the <b>single-model</b> configuration (the
 *   multi-model stage switched off) and under the <b>multi-model +
 *   reviewer</b> configuration (the configured models diagnosing and
 *   cross-reviewing each other);</li>
 *   <li>retrieval benchmark for the full 4-channel hybrid;</li>
 *   <li>retrieval ablation: BM25 lexical-only baseline vs the full hybrid;</li>
 *   <li>remediation metrics from persisted execution evidence.</li>
 * </ul>
 *
 * <p>The single/multi switch is the only in-process toggle the codebase
 * offers: {@code MultiModelInvestigationService.runStage} consults
 * {@code ModelRegistry.isEnabled()} on every call, which reads the live
 * {@link LlmProperties}. The comparison snapshots the operator's LLM
 * configuration, flips it per run, and restores it in a {@code finally}
 * block — even when a run fails. Because the shared configuration is
 * mutated, a comparison run must not overlap live investigations.
 *
 * <p>A reviewer-off agent configuration is deliberately <em>not</em> offered:
 * {@code MultiModelInvestigationService.falsify} falls back to the diagnosis
 * models as reviewers when no review-role model exists, so setting every
 * model to {@code roles: [diagnosis]} would still review — it would not
 * disable review. Disabling review needs a code change (e.g. a
 * {@code jark.llm.review-enabled} flag), not a configuration trick.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class BenchmarkComparisonService {

    /** Agent benchmark with the multi-model stage switched off. */
    public static final String SINGLE_MODEL_LABEL = "single-model";

    /** Agent benchmark with the configured models diagnosing + cross-reviewing. */
    public static final String MULTI_MODEL_LABEL = "multi-model-reviewer";

    private final AgentBenchmarkRunner agentBenchmarkRunner;
    private final RetrievalBenchmarkRunner retrievalBenchmarkRunner;
    private final AblationStudyService ablationStudyService;
    private final RemediationBenchmarkRunner remediationBenchmarkRunner;
    private final RagService ragService;
    private final LexicalRetriever lexicalRetriever;
    private final ContextAssemblerService contextAssemblerService;
    private final LlmProperties llmProperties;
    private final EmbeddingModel embeddingModel;
    private final VectorStore vectorStore;
    private final CodeRepositoryRepository codeRepositoryRepository;
    private final ObjectMapper objectMapper;

    /**
     * Runs the agent benchmark on the runnable dataset scenarios for one
     * repository, under whatever LLM configuration is currently active.
     * Which configuration that is — single or multi — is the operator's
     * boot-time choice; see {@link #runComparison(Long, int)} for both.
     */
    public AgentEvaluationReport runAgentBenchmark(Long repositoryId) {
        MultiLlmScenarioDataset dataset = MultiLlmScenarioDataset.load(objectMapper);
        log.info("Running agent benchmark for repository {}: {} runnable cases, {} skipped",
                repositoryId, dataset.runnableScenarios().size(), dataset.skippedScenarios().size());
        return agentBenchmarkRunner.run(dataset.toAgentBenchmarkDataset(repositoryId));
    }

    /** Runs the retrieval benchmark (full 4-channel hybrid) for one repository. */
    public RetrievalEvaluationReport runRetrievalBenchmark(Long repositoryId, int k) {
        requirePositiveK(k);
        return retrievalBenchmarkRunner.run(repositoryId, resolveWorkspacePath(repositoryId), k);
    }

    /**
     * Runs the retrieval ablation for one repository: BM25 lexical-only
     * baseline vs the full 4-channel hybrid, on the same cases derived from
     * the repository's indexed chunks.
     */
    public AblationStudyReport runRetrievalAblation(Long repositoryId, int k) {
        requirePositiveK(k);
        Path workspacePath = resolveWorkspacePath(repositoryId);
        ragService.indexRepository(repositoryId, workspacePath);
        List<RetrievalBenchmarkCase> cases = RetrievalBenchmarkDataset
                .fromIndexedChunks(repositoryId, ragService.getIndexedChunks(repositoryId))
                .cases();
        RagService baseline = new LexicalOnlyRagService(ragService, lexicalRetriever, contextAssemblerService);
        return ablationStudyService.compare(baseline, ragService, cases, k);
    }

    /**
     * Runs the full comparison for one repository and returns one combined
     * report. Retrieval runs first so the repository is indexed before the
     * agent benchmark investigates it.
     */
    public BenchmarkComparisonReport runComparison(Long repositoryId, int k) {
        requirePositiveK(k);
        MultiLlmScenarioDataset dataset = MultiLlmScenarioDataset.load(objectMapper);
        Path workspacePath = resolveWorkspacePath(repositoryId);
        BenchmarkComparisonReport.Environment environment = snapshotEnvironment();
        log.info("Running benchmark comparison for repository {}: dataset {} v{}, k={}",
                repositoryId, dataset.dataset(), dataset.version(), k);

        RetrievalEvaluationReport retrievalReport =
                retrievalBenchmarkRunner.run(repositoryId, workspacePath, k);
        AblationStudyReport ablationReport = runRetrievalAblation(repositoryId, k);
        List<BenchmarkComparisonReport.AgentConfigurationResult> agentResults =
                runAgentConfigurations(dataset.toAgentBenchmarkDataset(repositoryId));
        RemediationEvaluationReport remediationReport =
                remediationBenchmarkRunner.runForRepository(repositoryId);

        List<BenchmarkComparisonReport.SkippedScenario> skipped = dataset.skippedScenarios().stream()
                .map(scenario -> new BenchmarkComparisonReport.SkippedScenario(
                        scenario.id(), scenario.notRunnableReason()))
                .toList();

        return new BenchmarkComparisonReport(
                LocalDateTime.now(),
                repositoryId,
                dataset.dataset(),
                dataset.version(),
                k,
                environment,
                agentResults,
                retrievalReport,
                ablationReport,
                remediationReport,
                skipped);
    }

    /**
     * Runs the agent benchmark once per LLM configuration, restoring the
     * operator's configuration afterwards no matter what.
     */
    private List<BenchmarkComparisonReport.AgentConfigurationResult> runAgentConfigurations(
            AgentBenchmarkDataset dataset) {
        boolean originalEnabled = llmProperties.isMultiModelEnabled();
        List<ModelSpec> originalModels = copyModels(llmProperties.getModels());
        if (!originalEnabled || originalModels.isEmpty()) {
            log.warn("Benchmark comparison started with the multi-model stage disabled "
                    + "({} models configured); the multi-model run will use the same effective "
                    + "configuration as the single-model run. Boot with the default "
                    + "jark.llm.models for a real comparison.", originalModels.size());
        }

        List<BenchmarkComparisonReport.AgentConfigurationResult> results = new ArrayList<>();
        try {
            // Config A — single model: the multi-model stage is skipped entirely.
            llmProperties.setMultiModelEnabled(false);
            AgentEvaluationReport singleReport = agentBenchmarkRunner.run(dataset);
            results.add(new BenchmarkComparisonReport.AgentConfigurationResult(
                    SINGLE_MODEL_LABEL, false, List.of(), singleReport));

            // Config B — multi-model + reviewer: the configured models diagnose
            // and cross-review each other.
            llmProperties.setMultiModelEnabled(originalEnabled);
            llmProperties.setModels(copyModels(originalModels));
            AgentEvaluationReport multiReport = agentBenchmarkRunner.run(dataset);
            results.add(new BenchmarkComparisonReport.AgentConfigurationResult(
                    MULTI_MODEL_LABEL, originalEnabled,
                    modelIds(llmProperties.getModels()), multiReport));
        } finally {
            llmProperties.setMultiModelEnabled(originalEnabled);
            llmProperties.setModels(copyModels(originalModels));
        }
        return results;
    }

    private BenchmarkComparisonReport.Environment snapshotEnvironment() {
        List<String> models = llmProperties.getModels().stream()
                .map(spec -> spec.getId() + " (" + spec.getProvider() + "/" + spec.getModel()
                        + ") [" + String.join(", ", spec.getRoles()) + "]")
                .toList();
        return new BenchmarkComparisonReport.Environment(
                models,
                embeddingModel.getClass().getSimpleName(),
                vectorStore.getClass().getSimpleName());
    }

    private Path resolveWorkspacePath(Long repositoryId) {
        CodeRepository repository = codeRepositoryRepository.findById(repositoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Repository", repositoryId));
        if (repository.getLocalPath() == null || repository.getLocalPath().isBlank()) {
            throw new IllegalStateException("Repository " + repositoryId
                    + " has no local workspace path — ingest it before running the benchmark");
        }
        return Path.of(repository.getLocalPath());
    }

    private static void requirePositiveK(int k) {
        if (k <= 0) {
            throw new IllegalArgumentException("Evaluation k must be positive");
        }
    }

    private static List<String> modelIds(List<ModelSpec> models) {
        return models.stream().map(ModelSpec::getId).toList();
    }

    private static List<ModelSpec> copyModels(List<ModelSpec> models) {
        return models.stream().map(spec -> {
            ModelSpec copy = new ModelSpec();
            copy.setId(spec.getId());
            copy.setProvider(spec.getProvider());
            copy.setBaseUrl(spec.getBaseUrl());
            copy.setModel(spec.getModel());
            copy.setApiKeyEnv(spec.getApiKeyEnv());
            copy.setTimeoutMs(spec.getTimeoutMs());
            copy.setRoles(spec.getRoles() == null ? List.of() : List.copyOf(spec.getRoles()));
            return copy;
        }).toList();
    }
}
