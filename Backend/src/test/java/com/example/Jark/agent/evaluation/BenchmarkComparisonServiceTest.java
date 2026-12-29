package com.example.Jark.agent.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.vectorstore.SimpleVectorStore;

import com.example.Jark.agent.llm.LlmProperties;
import com.example.Jark.entity.CodeRepository;
import com.example.Jark.evaluation.remediation.RemediationBenchmarkRunner;
import com.example.Jark.evaluation.remediation.RemediationEvaluationMetrics;
import com.example.Jark.evaluation.remediation.RemediationEvaluationReport;
import com.example.Jark.exception.ResourceNotFoundException;
import com.example.Jark.repository.CodeRepositoryRepository;
import com.example.Jark.service.rag.ContextAssemblerService;
import com.example.Jark.service.rag.DeterministicEmbeddingModel;
import com.example.Jark.service.rag.RagService;
import com.example.Jark.service.rag.evaluation.AblationStudyReport;
import com.example.Jark.service.rag.evaluation.AblationStudyService;
import com.example.Jark.service.rag.evaluation.RetrievalBenchmarkRunner;
import com.example.Jark.service.rag.evaluation.RetrievalEvaluationReport;
import com.example.Jark.service.rag.retrieval.LexicalRetriever;
import com.example.Jark.dto.rag.CodeChunk;
import com.example.Jark.dto.rag.DocumentType;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Tests {@link BenchmarkComparisonService} with mocked runners: one comparison
 * run produces both agent configurations plus retrieval, ablation and
 * remediation sections, and the operator's LLM configuration is restored
 * afterwards — including when a run fails. Pure unit test: no Spring, no
 * database, no LLM.
 */
@ExtendWith(MockitoExtension.class)
class BenchmarkComparisonServiceTest {

    @Mock
    private AgentBenchmarkRunner agentBenchmarkRunner;

    @Mock
    private RetrievalBenchmarkRunner retrievalBenchmarkRunner;

    @Mock
    private AblationStudyService ablationStudyService;

    @Mock
    private RemediationBenchmarkRunner remediationBenchmarkRunner;

    @Mock
    private RagService ragService;

    @Mock
    private LexicalRetriever lexicalRetriever;

    @Mock
    private ContextAssemblerService contextAssemblerService;

    @Mock
    private CodeRepositoryRepository codeRepositoryRepository;

    private final LlmProperties llmProperties = new LlmProperties();

    private BenchmarkComparisonService service;

    private final RetrievalEvaluationReport retrievalReport =
            new RetrievalEvaluationReport(5, List.of(), 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
    private final AblationStudyReport ablationReport =
            new AblationStudyReport(retrievalReport, retrievalReport, 0.0, 0.0, 0.0, 0.0);
    private final RemediationEvaluationReport remediationReport = new RemediationEvaluationReport(
            LocalDateTime.now(), RemediationEvaluationMetrics.empty(), List.of());

    @BeforeEach
    void setUp() {
        llmProperties.setMultiModelEnabled(true);
        llmProperties.setModels(List.of(modelSpec("model-a", "llama3.1"), modelSpec("model-b", "qwen2.5-coder")));

        service = new BenchmarkComparisonService(
                agentBenchmarkRunner,
                retrievalBenchmarkRunner,
                ablationStudyService,
                remediationBenchmarkRunner,
                ragService,
                lexicalRetriever,
                contextAssemblerService,
                llmProperties,
                new DeterministicEmbeddingModel(),
                new SimpleVectorStore(new DeterministicEmbeddingModel()),
                codeRepositoryRepository,
                new ObjectMapper());

        CodeRepository repository = new CodeRepository();
        repository.setLocalPath("/tmp/fixture");
        when(codeRepositoryRepository.findById(42L)).thenReturn(Optional.of(repository));
        CodeChunk chunk = CodeChunk.builder().id("c1")
                .className("com.example.fixture.controller.UserController")
                .documentType(DocumentType.SOURCE_CODE)
                .content("UserController deleteUser authorization")
                .build();
        when(ragService.indexRepository(eq(42L), any(Path.class))).thenReturn(List.of(chunk));
        when(ragService.getIndexedChunks(42L)).thenReturn(List.of(chunk));
        when(retrievalBenchmarkRunner.run(eq(42L), any(Path.class), eq(5))).thenReturn(retrievalReport);
        when(ablationStudyService.compare(any(), any(), any(), eq(5))).thenReturn(ablationReport);
        when(remediationBenchmarkRunner.runForRepository(42L)).thenReturn(remediationReport);
    }

    @Test
    void runComparison_producesBothAgentConfigurationsAndRestoresLlmConfig() {
        AgentEvaluationReport singleReport = AgentEvaluationReport.empty();
        AgentEvaluationReport multiReport = new AgentEvaluationReport(
                LocalDateTime.now(), AgentEvaluationMetrics.empty(), List.of());
        when(agentBenchmarkRunner.run(any())).thenReturn(singleReport, multiReport);

        BenchmarkComparisonReport report = service.runComparison(42L, 5);

        assertEquals(42L, report.repositoryId());
        assertEquals("jark-multillm-benchmark", report.dataset());
        assertEquals(2, report.datasetVersion());
        assertEquals(5, report.k());

        assertEquals(2, report.agentConfigurations().size());
        BenchmarkComparisonReport.AgentConfigurationResult single = report.agentConfigurations().get(0);
        assertEquals("single-model", single.label());
        assertFalse(single.multiModelEnabled());
        assertTrue(single.modelIds().isEmpty());
        assertEquals(singleReport, single.report());
        BenchmarkComparisonReport.AgentConfigurationResult multi = report.agentConfigurations().get(1);
        assertEquals("multi-model-reviewer", multi.label());
        assertTrue(multi.multiModelEnabled());
        assertEquals(List.of("model-a", "model-b"), multi.modelIds());
        assertEquals(multiReport, multi.report());

        assertEquals(List.of(
                "model-a (ollama/llama3.1) [diagnosis, review]",
                "model-b (ollama/qwen2.5-coder) [diagnosis, review]"),
                report.environment().models());
        assertEquals("DeterministicEmbeddingModel", report.environment().embeddingModel());
        assertEquals("SimpleVectorStore", report.environment().vectorStore());

        assertEquals(List.of("insuf-01-ambiguous-report", "insuf-02-external-cause"),
                report.skippedScenarios().stream()
                        .map(BenchmarkComparisonReport.SkippedScenario::id).toList());
        report.skippedScenarios().forEach(s -> assertFalse(s.reason().isBlank()));

        verify(agentBenchmarkRunner, times(2)).run(any());
        verify(retrievalBenchmarkRunner, times(1)).run(eq(42L), any(Path.class), eq(5));
        verify(ablationStudyService, times(1)).compare(any(), any(), any(), eq(5));
        verify(remediationBenchmarkRunner, times(1)).runForRepository(42L);

        // The operator's configuration is exactly as it was before the run.
        assertTrue(llmProperties.isMultiModelEnabled());
        assertEquals(List.of("model-a", "model-b"),
                llmProperties.getModels().stream().map(LlmProperties.ModelSpec::getId).toList());
        assertEquals(List.of("diagnosis", "review"), llmProperties.getModels().get(0).getRoles());

        String markdown = report.toMarkdown();
        assertTrue(markdown.contains("single-model"));
        assertTrue(markdown.contains("multi-model-reviewer"));
        assertTrue(markdown.contains("insuf-01-ambiguous-report"));
        assertTrue(markdown.contains("DeterministicEmbeddingModel"));
    }

    @Test
    void runComparison_agentRunFailure_stillRestoresLlmConfig() {
        when(agentBenchmarkRunner.run(any())).thenThrow(new RuntimeException("Ollama unreachable"));

        assertThrows(RuntimeException.class, () -> service.runComparison(42L, 5));

        assertTrue(llmProperties.isMultiModelEnabled());
        assertEquals(List.of("model-a", "model-b"),
                llmProperties.getModels().stream().map(LlmProperties.ModelSpec::getId).toList());
        assertEquals(List.of("diagnosis", "review"), llmProperties.getModels().get(0).getRoles());
    }

    @Test
    void runAgentBenchmark_usesRunnableDatasetOnly() {
        when(agentBenchmarkRunner.run(any())).thenReturn(AgentEvaluationReport.empty());

        AgentEvaluationReport report = service.runAgentBenchmark(42L);

        assertEquals(AgentEvaluationReport.empty().metrics(), report.metrics());
        verify(agentBenchmarkRunner, times(1)).run(
                argThat(dataset -> dataset != null && dataset.size() == 15));
    }

    @Test
    void runRetrievalBenchmark_rejectsNonPositiveK() {
        assertThrows(IllegalArgumentException.class, () -> service.runRetrievalBenchmark(42L, 0));
        assertThrows(IllegalArgumentException.class, () -> service.runComparison(42L, -1));
    }

    @Test
    void runRetrievalBenchmark_unknownRepository_throwsNotFound() {
        when(codeRepositoryRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.runRetrievalBenchmark(99L, 5));
    }

    @Test
    void runRetrievalBenchmark_repositoryWithoutLocalPath_throwsIllegalState() {
        CodeRepository repository = new CodeRepository();
        when(codeRepositoryRepository.findById(43L)).thenReturn(Optional.of(repository));

        assertThrows(IllegalStateException.class, () -> service.runRetrievalBenchmark(43L, 5));
    }

    private LlmProperties.ModelSpec modelSpec(String id, String model) {
        LlmProperties.ModelSpec spec = new LlmProperties.ModelSpec();
        spec.setId(id);
        spec.setProvider("ollama");
        spec.setModel(model);
        spec.setRoles(List.of("diagnosis", "review"));
        return spec;
    }
}
