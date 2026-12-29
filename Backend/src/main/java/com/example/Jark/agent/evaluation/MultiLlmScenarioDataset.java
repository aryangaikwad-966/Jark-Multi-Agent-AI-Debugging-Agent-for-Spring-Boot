package com.example.Jark.agent.evaluation;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Loads the hand-written multi-LLM benchmark dataset
 * ({@code evaluation/benchmark/multillm-scenarios.json} from the main classpath) and
 * maps its runnable scenarios to {@link AgentBenchmarkCase}s.
 *
 * <p>A scenario is runnable when it references real fixture code (see its
 * {@code fixtureFiles}) and has a diagnosable root cause. The two
 * insufficient-evidence scenarios ({@code insuf-01}, {@code insuf-02}) are
 * not runnable through {@link AgentBenchmarkRunner}: that runner only
 * classifies TP/FP/FN from a produced finding, so it cannot score a correct
 * abstention. They stay in the dataset with a stated reason and are judged
 * from the investigation analysis (hypotheses + challenge verdicts) instead.
 */
public final class MultiLlmScenarioDataset {

    /** Dataset file on the main classpath. */
    public static final String CLASSPATH_LOCATION = "evaluation/benchmark/multillm-scenarios.json";

    private final String dataset;
    private final int version;
    private final List<Scenario> scenarios;

    private MultiLlmScenarioDataset(String dataset, int version, List<Scenario> scenarios) {
        this.dataset = dataset;
        this.version = version;
        this.scenarios = List.copyOf(scenarios);
    }

    /**
     * Loads the dataset from the main classpath.
     *
     * @throws IllegalStateException when the file is missing or unparseable
     */
    public static MultiLlmScenarioDataset load(ObjectMapper objectMapper) {
        try (InputStream in = MultiLlmScenarioDataset.class.getClassLoader()
                .getResourceAsStream(CLASSPATH_LOCATION)) {
            if (in == null) {
                throw new IllegalStateException(
                        "Benchmark dataset not found on classpath: " + CLASSPATH_LOCATION);
            }
            RawDataset raw = objectMapper.readValue(in, RawDataset.class);
            return new MultiLlmScenarioDataset(raw.dataset(), raw.version(), raw.scenarios());
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Failed to load benchmark dataset: " + CLASSPATH_LOCATION, e);
        }
    }

    public String dataset() {
        return dataset;
    }

    public int version() {
        return version;
    }

    /** All scenarios, runnable and skipped, in file order. */
    public List<Scenario> scenarios() {
        return scenarios;
    }

    /** Scenarios with a diagnosable root cause backed by fixture code. */
    public List<Scenario> runnableScenarios() {
        return scenarios.stream().filter(Scenario::runnable).toList();
    }

    /** Scenarios excluded from the agent runner, with their stated reasons. */
    public List<Scenario> skippedScenarios() {
        return scenarios.stream().filter(s -> !s.runnable()).toList();
    }

    /**
     * Maps the runnable scenarios to benchmark cases for the given repository.
     * Every case investigates the same fixture repository: the dataset's
     * ground truth only holds against the fixture code it references.
     */
    public AgentBenchmarkDataset toAgentBenchmarkDataset(Long repositoryId) {
        List<AgentBenchmarkCase> cases = runnableScenarios().stream()
                .map(scenario -> new AgentBenchmarkCase(
                        scenario.id(),
                        scenario.title(),
                        repositoryId,
                        scenario.problemStatement(),
                        scenario.expectedRootCause(),
                        Set.copyOf(scenario.keyEvidence())))
                .toList();
        return AgentBenchmarkDataset.fromCases(cases);
    }

    /** One hand-written scenario from the dataset file. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Scenario(
            String id,
            String title,
            String problemStatement,
            String expectedRootCause,
            List<String> keyEvidence,
            List<String> acceptableAlternatives,
            boolean insufficientEvidence,
            String note,
            List<String> fixtureFiles,
            String notRunnableReason) {

        public Scenario {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("Scenario id cannot be blank");
            }
            if (problemStatement == null || problemStatement.isBlank()) {
                throw new IllegalArgumentException("Scenario " + id + " needs a problemStatement");
            }
            if (expectedRootCause == null || expectedRootCause.isBlank()) {
                throw new IllegalArgumentException("Scenario " + id + " needs an expectedRootCause");
            }
            keyEvidence = keyEvidence == null ? List.of() : List.copyOf(keyEvidence);
            acceptableAlternatives = acceptableAlternatives == null
                    ? List.of() : List.copyOf(acceptableAlternatives);
            fixtureFiles = fixtureFiles == null ? List.of() : List.copyOf(fixtureFiles);
            if (insufficientEvidence && (notRunnableReason == null || notRunnableReason.isBlank())) {
                throw new IllegalArgumentException(
                        "Scenario " + id + " is insufficient-evidence but states no notRunnableReason");
            }
            if (!insufficientEvidence && fixtureFiles.isEmpty()) {
                throw new IllegalArgumentException(
                        "Scenario " + id + " is runnable but names no fixtureFiles backing it");
            }
        }

        /** Runnable when the scenario has a diagnosable root cause (i.e. it is not an abstention case). */
        public boolean runnable() {
            return !insufficientEvidence;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RawDataset(
            String dataset,
            int version,
            String description,
            String fixtureRepo,
            @JsonProperty("scenarios") List<Scenario> scenarios) {

        private RawDataset {
            if (scenarios == null || scenarios.isEmpty()) {
                throw new IllegalArgumentException("Benchmark dataset has no scenarios");
            }
            scenarios = List.copyOf(scenarios);
        }
    }
}
