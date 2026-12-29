package com.example.Jark.agent.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Loads the multi-LLM benchmark dataset from the main classpath and enforces
 * that every runnable scenario is backed by real fixture code: each listed
 * fixture file must exist, contain the class it is cited for, and every
 * class-like name in the scenario's key evidence must resolve to a fixture
 * file or to the fixture file's contents. Pure unit test — no Spring, no
 * database, no LLM — so it runs in the ordinary CI unit job.
 */
class MultiLlmScenarioDatasetTest {

    private static final String FIXTURE_ROOT = "fixtures/security-bug-repo/";

    /**
     * Framework vocabulary that may appear in key evidence without being a
     * fixture class: Spring types and annotations, not code this repo owns.
     */
    private static final Set<String> FRAMEWORK_TERMS = Set.of("Propagation", "Spring", "Boot");

    private static final Pattern CLASS_LIKE_TOKEN = Pattern.compile("[A-Z][a-z][A-Za-z0-9]*");

    @Test
    void load_datasetHasSeventeenScenarios_fifteenRunnable_twoSkipped() {
        MultiLlmScenarioDataset dataset = MultiLlmScenarioDataset.load(new ObjectMapper());

        assertEquals("jark-multillm-benchmark", dataset.dataset());
        assertEquals(2, dataset.version());
        assertEquals(17, dataset.scenarios().size());
        assertEquals(15, dataset.runnableScenarios().size());
        assertEquals(2, dataset.skippedScenarios().size());
        assertEquals(List.of("insuf-01-ambiguous-report", "insuf-02-external-cause"),
                dataset.skippedScenarios().stream()
                        .map(MultiLlmScenarioDataset.Scenario::id).toList());
        dataset.skippedScenarios().forEach(scenario ->
                assertFalse(scenario.notRunnableReason().isBlank(),
                        scenario.id() + " must state why it is not runnable"));
    }

    @Test
    void runnableScenarios_everyFixtureFileExistsAndContainsItsClass() throws IOException {
        MultiLlmScenarioDataset dataset = MultiLlmScenarioDataset.load(new ObjectMapper());

        for (MultiLlmScenarioDataset.Scenario scenario : dataset.runnableScenarios()) {
            assertFalse(scenario.fixtureFiles().isEmpty(),
                    scenario.id() + " names no fixtureFiles backing it");
            for (String fixtureFile : scenario.fixtureFiles()) {
                String content = readFixtureFile(fixtureFile);
                assertFalse(content.isBlank(), scenario.id() + ": fixture file is empty: " + fixtureFile);
                assertClassBacked(scenario.id(), fixtureFile, content);
            }
        }
    }

    @Test
    void runnableScenarios_keyEvidenceClassNamesResolveToFixtureCode() throws IOException {
        MultiLlmScenarioDataset dataset = MultiLlmScenarioDataset.load(new ObjectMapper());

        for (MultiLlmScenarioDataset.Scenario scenario : dataset.runnableScenarios()) {
            String joinedFixtureContent = readJoinedFixtureContent(scenario.fixtureFiles());
            Set<String> fixtureClassNames = scenario.fixtureFiles().stream()
                    .filter(path -> path.endsWith(".java"))
                    .map(path -> path.substring(path.lastIndexOf('/') + 1, path.length() - ".java".length()))
                    .collect(java.util.stream.Collectors.toSet());

            for (String evidence : scenario.keyEvidence()) {
                Matcher matcher = CLASS_LIKE_TOKEN.matcher(evidence);
                while (matcher.find()) {
                    String token = matcher.group();
                    if (token.length() <= 2 || FRAMEWORK_TERMS.contains(token)) {
                        continue;
                    }
                    assertTrue(fixtureClassNames.contains(token) || joinedFixtureContent.contains(token),
                            scenario.id() + ": key evidence names '" + token
                                    + "' but no fixture file backs it: " + evidence);
                }
            }
        }
    }

    @Test
    void toAgentBenchmarkDataset_mapsRunnableScenariosForTheRepository() {
        MultiLlmScenarioDataset dataset = MultiLlmScenarioDataset.load(new ObjectMapper());

        AgentBenchmarkDataset benchmarkDataset = dataset.toAgentBenchmarkDataset(7L);

        assertEquals(15, benchmarkDataset.size());
        assertEquals(dataset.runnableScenarios().stream()
                        .map(MultiLlmScenarioDataset.Scenario::id).toList(),
                benchmarkDataset.cases().stream().map(AgentBenchmarkCase::caseId).toList());
        for (AgentBenchmarkCase benchmarkCase : benchmarkDataset.cases()) {
            assertEquals(7L, benchmarkCase.repositoryId());
            MultiLlmScenarioDataset.Scenario scenario = dataset.runnableScenarios().stream()
                    .filter(s -> s.id().equals(benchmarkCase.caseId())).findFirst().orElseThrow();
            assertEquals(scenario.problemStatement(), benchmarkCase.userRequest());
            assertEquals(scenario.expectedRootCause(), benchmarkCase.expectedFinding());
            assertEquals(Set.copyOf(scenario.keyEvidence()), benchmarkCase.expectedEvidenceFields());
        }
    }

    private void assertClassBacked(String scenarioId, String fixtureFile, String content) {
        if (fixtureFile.endsWith(".java")) {
            String className = fixtureFile.substring(
                    fixtureFile.lastIndexOf('/') + 1, fixtureFile.length() - ".java".length());
            assertTrue(content.contains(className),
                    scenarioId + ": " + fixtureFile + " does not contain class " + className);
        } else if (fixtureFile.endsWith(".yml")) {
            // YAML nests the keys (spring: -> datasource: -> url:), so the
            // dotted property name never appears literally.
            assertTrue(content.contains("datasource:") && content.contains("url:"),
                    scenarioId + ": " + fixtureFile + " does not contain the datasource URL evidence");
        } else if (fixtureFile.endsWith("pom.xml")) {
            assertTrue(content.contains("jackson-databind"),
                    scenarioId + ": " + fixtureFile + " does not contain the pinned dependency evidence");
        }
    }

    private String readJoinedFixtureContent(List<String> fixtureFiles) throws IOException {
        StringBuilder joined = new StringBuilder();
        for (String fixtureFile : fixtureFiles) {
            joined.append(readFixtureFile(fixtureFile)).append("\n");
        }
        return joined.toString();
    }

    private String readFixtureFile(String fixtureFile) throws IOException {
        try (InputStream in = getClass().getClassLoader()
                .getResourceAsStream(FIXTURE_ROOT + fixtureFile)) {
            assertTrue(in != null, "Fixture file missing from test classpath: " + FIXTURE_ROOT + fixtureFile);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
