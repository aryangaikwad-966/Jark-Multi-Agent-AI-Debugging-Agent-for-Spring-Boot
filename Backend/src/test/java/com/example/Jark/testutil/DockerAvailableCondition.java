package com.example.Jark.testutil;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.testcontainers.DockerClientFactory;

/**
 * JUnit 5 execution condition that disables a test class or method when no
 * Docker daemon is available. Unlike an {@code assumeTrue} in
 * {@code @BeforeAll}, a condition is evaluated before the Spring test context
 * is created, so a {@code @SpringBootTest} / {@code @DataJpaTest} that needs a
 * Testcontainers database is reported as skipped — not failed — on a machine
 * without Docker. This is the same outcome the Qdrant integration test gets
 * from its {@code assumeTrue(DockerClientFactory...isDockerAvailable())}, but
 * usable for Spring-backed tests where the context itself needs Docker.
 */
public class DockerAvailableCondition implements ExecutionCondition {

    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        boolean available = false;
        try {
            available = DockerClientFactory.instance().isDockerAvailable();
        } catch (Exception e) {
            available = false;
        }
        return available
                ? ConditionEvaluationResult.enabled("Docker is available")
                : ConditionEvaluationResult.disabled(
                        "Docker is not available — skipping Docker-backed test");
    }
}
