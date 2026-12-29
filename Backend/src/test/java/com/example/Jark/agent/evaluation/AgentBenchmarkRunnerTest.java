package com.example.Jark.agent.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.example.Jark.agent.service.InvestigationAgentService;
import com.example.Jark.entity.AgentTrace;
import com.example.Jark.entity.Finding;
import com.example.Jark.entity.Investigation;
import com.example.Jark.repository.AgentTraceRepository;
import com.example.Jark.repository.FindingRepository;

/**
 * Tests {@link AgentBenchmarkRunner} by running it against mocked
 * investigation/trace/finding collaborators — the runner's outcome
 * classification (TP/FP/FN) and its precision/recall/F1 aggregation are
 * exercised for real, with no LLM, database or Spring context.
 */
@ExtendWith(MockitoExtension.class)
class AgentBenchmarkRunnerTest {

    @Mock
    private InvestigationAgentService investigationAgentService;

    @Mock
    private AgentTraceRepository agentTraceRepository;

    @Mock
    private FindingRepository findingRepository;

    private AgentBenchmarkRunner runner;

    @BeforeEach
    void setUp() {
        runner = new AgentBenchmarkRunner(investigationAgentService, agentTraceRepository, findingRepository);
    }

    @Test
    void run_matchingFinding_countsTruePositive() {
        AgentBenchmarkCase benchmarkCase = sec001Case(1L);
        stubInvestigation(1L, completedInvestigation(1L));
        when(agentTraceRepository.findByInvestigationIdOrderByTimestampAsc(1L)).thenReturn(List.of(
                trace("TOOL_CALL", "security authorization review of the endpoint"),
                trace("TOOL_CALL", null),
                trace("DECISION", null)));
        when(findingRepository.findByInvestigationId(1L)).thenReturn(List.of(
                confirmedFinding("The deleteUser endpoint in UserController is missing @PreAuthorize "
                        + "annotation, allowing unauthorized access")));

        AgentEvaluationReport report = runner.run(AgentBenchmarkDataset.fromCases(List.of(benchmarkCase)));

        assertNotNull(report);
        assertNotNull(report.metrics());
        assertEquals(1, report.metrics().totalCases());
        assertEquals(1, report.metrics().truePositives());
        assertEquals(0, report.metrics().falsePositives());
        assertEquals(0, report.metrics().falseNegatives());
        assertEquals(1.0, report.metrics().investigationSuccessRate());
        assertEquals(1.0, report.metrics().precision());
        assertEquals(1.0, report.metrics().recall());
        assertEquals(1.0, report.metrics().f1Score());
        assertEquals(2.0, report.metrics().averageToolCalls());
        assertEquals(1.0, report.metrics().averageIterations());
        assertEquals(1, report.metrics().evidenceValidCases());
        assertEquals(1.0, report.metrics().evidenceValidityRate());

        assertEquals(1, report.caseResults().size());
        AgentEvaluationReport.AgentCaseResult result = report.caseResults().get(0);
        assertEquals(AgentEvaluationReport.CaseOutcome.TP, result.outcome());
        assertEquals(2, result.toolCallCount());
        assertEquals(1, result.iterationCount());
        assertTrue(result.evidenceValid());
        assertTrue(result.traceComplete());
        assertEquals(3, result.traceCount());
    }

    @Test
    void run_investigationFailure_countsFalseNegative() {
        AgentBenchmarkCase benchmarkCase = sec001Case(1L);
        when(investigationAgentService.orchestrateInvestigation(1L, benchmarkCase.userRequest()))
                .thenThrow(new RuntimeException("Ollama unreachable"));

        AgentEvaluationReport report = runner.run(AgentBenchmarkDataset.fromCases(List.of(benchmarkCase)));

        assertEquals(1, report.metrics().totalCases());
        assertEquals(0, report.metrics().truePositives());
        assertEquals(0, report.metrics().falsePositives());
        assertEquals(1, report.metrics().falseNegatives());
        assertEquals(0.0, report.metrics().investigationSuccessRate());
        assertEquals(0.0, report.metrics().precision());
        assertEquals(0.0, report.metrics().recall());
        assertEquals(0.0, report.metrics().f1Score());

        AgentEvaluationReport.AgentCaseResult result = report.caseResults().get(0);
        assertEquals(AgentEvaluationReport.CaseOutcome.FN, result.outcome());
        assertEquals("Ollama unreachable", result.errorMessage());
        assertFalse(result.traceComplete());
    }

    @Test
    void run_unrelatedFinding_countsFalsePositive() {
        AgentBenchmarkCase benchmarkCase = sec001Case(1L);
        stubInvestigation(1L, completedInvestigation(1L));
        when(agentTraceRepository.findByInvestigationIdOrderByTimestampAsc(1L)).thenReturn(List.of(
                trace("TOOL_CALL", null),
                trace("DECISION", null)));
        when(findingRepository.findByInvestigationId(1L)).thenReturn(List.of(
                confirmedFinding("Null pointer in OrderService when quantity is negative")));

        AgentEvaluationReport report = runner.run(AgentBenchmarkDataset.fromCases(List.of(benchmarkCase)));

        assertEquals(1, report.metrics().totalCases());
        assertEquals(0, report.metrics().truePositives());
        assertEquals(1, report.metrics().falsePositives());
        assertEquals(0, report.metrics().falseNegatives());
        assertEquals(0.0, report.metrics().precision());
        assertEquals(AgentEvaluationReport.CaseOutcome.FP, report.caseResults().get(0).outcome());
    }

    @Test
    void run_mixedOutcomes_aggregatesPrecisionRecallAndF1() {
        AgentBenchmarkCase tpCase = sec001Case(1L);
        AgentBenchmarkCase fpCase = sec001Case(2L);
        AgentBenchmarkCase fnCase = sec001Case(3L);

        when(investigationAgentService.orchestrateInvestigation(anyLong(), anyString()))
                .thenAnswer(invocation -> {
                    Long repositoryId = invocation.getArgument(0);
                    if (repositoryId == 3L) {
                        throw new RuntimeException("Ollama unreachable");
                    }
                    return completedInvestigation(repositoryId);
                });
        when(agentTraceRepository.findByInvestigationIdOrderByTimestampAsc(anyLong()))
                .thenAnswer(invocation -> {
                    Long investigationId = invocation.getArgument(0);
                    if (investigationId == 1L) {
                        return List.of(
                                trace("TOOL_CALL", "security authorization review of the endpoint"),
                                trace("TOOL_CALL", null),
                                trace("DECISION", null));
                    }
                    if (investigationId == 2L) {
                        return List.of(trace("TOOL_CALL", null), trace("DECISION", null));
                    }
                    return List.of();
                });
        when(findingRepository.findByInvestigationId(anyLong()))
                .thenAnswer(invocation -> {
                    Long investigationId = invocation.getArgument(0);
                    if (investigationId == 1L) {
                        return List.of(confirmedFinding(
                                "The deleteUser endpoint in UserController is missing @PreAuthorize "
                                        + "annotation, allowing unauthorized access"));
                    }
                    if (investigationId == 2L) {
                        return List.of(confirmedFinding(
                                "Null pointer in OrderService when quantity is negative"));
                    }
                    return List.of();
                });

        AgentEvaluationReport report = runner.run(
                AgentBenchmarkDataset.fromCases(List.of(tpCase, fpCase, fnCase)));

        assertEquals(3, report.metrics().totalCases());
        assertEquals(1, report.metrics().truePositives());
        assertEquals(1, report.metrics().falsePositives());
        assertEquals(1, report.metrics().falseNegatives());
        assertEquals(1.0 / 3.0, report.metrics().investigationSuccessRate(), 0.001);
        assertEquals(0.5, report.metrics().precision(), 0.001);
        assertEquals(0.5, report.metrics().recall(), 0.001);
        assertEquals(0.5, report.metrics().f1Score(), 0.001);
        assertEquals(2.0, report.metrics().averageToolCalls());
        assertEquals(List.of(
                AgentEvaluationReport.CaseOutcome.TP,
                AgentEvaluationReport.CaseOutcome.FP,
                AgentEvaluationReport.CaseOutcome.FN),
                report.caseResults().stream().map(AgentEvaluationReport.AgentCaseResult::outcome).toList());
    }

    @Test
    void run_emptyDataset_returnsZeroedMetrics() {
        AgentEvaluationReport report = runner.run(AgentBenchmarkDataset.fromCases(List.of()));

        assertEquals(0, report.metrics().totalCases());
        assertEquals(0.0, report.metrics().investigationSuccessRate());
        assertEquals(0.0, report.metrics().precision());
        assertEquals(0.0, report.metrics().recall());
        assertEquals(0.0, report.metrics().f1Score());
        assertTrue(report.caseResults().isEmpty());
        verifyNoInteractions(investigationAgentService);
    }

    private AgentBenchmarkCase sec001Case(Long repositoryId) {
        return new AgentBenchmarkCase(
                "SEC-001",
                "Missing @PreAuthorize on sensitive endpoint",
                repositoryId,
                "Investigate the UserController and check if the deleteUser endpoint has proper authorization",
                "The deleteUser endpoint in UserController is missing @PreAuthorize annotation, allowing unauthorized access",
                Set.of("endpoint", "authorization", "security"));
    }

    private void stubInvestigation(Long repositoryId, Investigation investigation) {
        when(investigationAgentService.orchestrateInvestigation(eq(repositoryId), anyString()))
                .thenReturn(investigation);
    }

    private Investigation completedInvestigation(Long id) {
        Investigation investigation = new Investigation();
        investigation.setId(id);
        investigation.setStatus("COMPLETED");
        return investigation;
    }

    private AgentTrace trace(String stepType, String outputData) {
        AgentTrace trace = new AgentTrace();
        trace.setStepType(stepType);
        trace.setOutputData(outputData);
        return trace;
    }

    private Finding confirmedFinding(String description) {
        Finding finding = new Finding();
        finding.setValidationStatus("CONFIRMED");
        finding.setDescription(description);
        return finding;
    }
}
