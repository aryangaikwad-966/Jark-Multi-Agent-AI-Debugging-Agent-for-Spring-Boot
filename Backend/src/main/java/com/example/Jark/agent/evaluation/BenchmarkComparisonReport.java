package com.example.Jark.agent.evaluation;

import java.time.LocalDateTime;
import java.util.List;

import com.example.Jark.evaluation.remediation.RemediationEvaluationReport;
import com.example.Jark.service.rag.evaluation.AblationStudyReport;
import com.example.Jark.service.rag.evaluation.RetrievalEvaluationReport;

/**
 * One combined benchmark report for a repository: the agent benchmark run
 * under each LLM configuration, the retrieval benchmark, the retrieval
 * ablation, and the remediation metrics — plus the environment the numbers
 * were measured in.
 *
 * <p>Every number in this report comes from a run that actually executed.
 * Configurations that did not run are absent, never zero-filled: a missing
 * section means "not measured", not "measured as zero".
 */
public record BenchmarkComparisonReport(
        LocalDateTime timestamp,
        Long repositoryId,
        String dataset,
        int datasetVersion,
        int k,
        Environment environment,
        List<AgentConfigurationResult> agentConfigurations,
        RetrievalEvaluationReport retrieval,
        AblationStudyReport retrievalAblation,
        RemediationEvaluationReport remediation,
        List<SkippedScenario> skippedScenarios) {

    public BenchmarkComparisonReport {
        agentConfigurations = List.copyOf(agentConfigurations);
        skippedScenarios = List.copyOf(skippedScenarios);
    }

    /** The environment a run was measured in: models, embedding and store. */
    public record Environment(
            List<String> models,
            String embeddingModel,
            String vectorStore) {
        public Environment {
            models = List.copyOf(models);
        }
    }

    /** One agent-benchmark run: the configuration label, its effective config, and its report. */
    public record AgentConfigurationResult(
            String label,
            boolean multiModelEnabled,
            List<String> modelIds,
            AgentEvaluationReport report) {
        public AgentConfigurationResult {
            modelIds = List.copyOf(modelIds);
        }
    }

    /** A dataset scenario excluded from the agent runner, with its stated reason. */
    public record SkippedScenario(String id, String reason) {
    }

    /** The full combined report as markdown, for release notes or a saved run file. */
    public String toMarkdown() {
        StringBuilder sb = new StringBuilder();
        sb.append("# Jark Benchmark Comparison\n\n");
        sb.append("**Generated:** ").append(timestamp).append("\n\n");
        sb.append("**Repository ID:** ").append(repositoryId).append("\n\n");
        sb.append("**Dataset:** ").append(dataset).append(" (v").append(datasetVersion).append(")\n\n");
        sb.append("**Retrieval k:** ").append(k).append("\n\n");

        sb.append("## Environment\n\n");
        sb.append("**Models:**\n\n");
        if (environment.models().isEmpty()) {
            sb.append("- (none configured)\n");
        } else {
            environment.models().forEach(model -> sb.append("- ").append(model).append("\n"));
        }
        sb.append("\n**Embedding model:** ").append(environment.embeddingModel()).append("\n\n");
        sb.append("**Vector store:** ").append(environment.vectorStore()).append("\n\n");

        sb.append("## Agent benchmark — single-model vs multi-model\n\n");
        sb.append("| Configuration | Cases | Precision | Recall | F1 | Success rate | Evidence validity |\n");
        sb.append("|---|---:|---:|---:|---:|---:|---:|\n");
        for (AgentConfigurationResult config : agentConfigurations) {
            AgentEvaluationMetrics m = config.report().metrics();
            sb.append(String.format("| %s | %d | %.4f | %.4f | %.4f | %.4f | %.4f |%n",
                    config.label(), m.totalCases(), m.precision(), m.recall(), m.f1Score(),
                    m.investigationSuccessRate(), m.evidenceValidityRate()));
        }
        sb.append("\n");
        for (AgentConfigurationResult config : agentConfigurations) {
            sb.append("### ").append(config.label()).append("\n\n");
            sb.append("Multi-model stage: ").append(config.multiModelEnabled() ? "on" : "off").append("\n\n");
            sb.append("Models: ").append(config.modelIds().isEmpty()
                    ? "(none)" : String.join(", ", config.modelIds())).append("\n\n");
            sb.append(config.report().toMarkdown()).append("\n");
        }

        sb.append("## Retrieval benchmark (full 4-channel hybrid)\n\n");
        sb.append(retrieval.toMarkdown()).append("\n\n");

        sb.append("## Retrieval ablation — lexical-only baseline vs full hybrid\n\n");
        sb.append("Baseline: BM25 lexical retrieval only (no vector, symbol or dependency "
                + "channel, no RRF fusion). Positive deltas favour full RAG.\n\n");
        sb.append(retrievalAblation.toMarkdown()).append("\n\n");

        sb.append("## Remediation (persisted execution evidence)\n\n");
        sb.append(remediation.toMarkdown()).append("\n\n");

        if (!skippedScenarios.isEmpty()) {
            sb.append("## Skipped scenarios\n\n");
            sb.append("Not run through the agent benchmark — see the dataset file for the "
                    + "reason each one is judged from the investigation analysis instead.\n\n");
            for (SkippedScenario skipped : skippedScenarios) {
                sb.append("- **").append(skipped.id()).append(":** ")
                        .append(skipped.reason()).append("\n");
            }
            sb.append("\n");
        }

        return sb.toString();
    }
}
