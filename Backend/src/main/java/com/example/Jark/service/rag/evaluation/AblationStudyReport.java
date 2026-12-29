package com.example.Jark.service.rag.evaluation;

/**
 * Comparison between a deterministic baseline and full repository-aware RAG.
 */
public record AblationStudyReport(
        RetrievalEvaluationReport baseline,
        RetrievalEvaluationReport fullRag,
        double recallImprovement,
        double precisionImprovement,
        double ndcgImprovement,
        double investigationSuccessImprovement) {

    /** Baseline vs full RAG, with the measured deltas. Positive deltas favour full RAG. */
    public String toMarkdown() {
        StringBuilder sb = new StringBuilder();
        sb.append("| Metric | Baseline | Full RAG | Delta |\n");
        sb.append("|---|---:|---:|---:|\n");
        sb.append(String.format("| Recall@%d | %.4f | %.4f | %+.4f |%n",
                fullRag.k(), baseline.meanRecallAtK(), fullRag.meanRecallAtK(), recallImprovement));
        sb.append(String.format("| Precision@%d | %.4f | %.4f | %+.4f |%n",
                fullRag.k(), baseline.meanPrecisionAtK(), fullRag.meanPrecisionAtK(), precisionImprovement));
        sb.append(String.format("| NDCG@%d | %.4f | %.4f | %+.4f |%n",
                fullRag.k(), baseline.meanNdcgAtK(), fullRag.meanNdcgAtK(), ndcgImprovement));
        sb.append(String.format("| Investigation success | %.4f | %.4f | %+.4f |%n",
                baseline.meanInvestigationSuccessRate(), fullRag.meanInvestigationSuccessRate(),
                investigationSuccessImprovement));
        return sb.toString();
    }
}
