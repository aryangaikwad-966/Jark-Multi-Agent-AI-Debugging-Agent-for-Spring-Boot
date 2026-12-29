package com.example.Jark.service;

import com.example.Jark.entity.Plan;
import com.example.Jark.entity.Remediation;
import com.example.Jark.entity.VerificationResult;
import com.example.Jark.repository.PlanRepository;
import com.example.Jark.repository.RemediationRepository;
import com.example.Jark.repository.VerificationResultRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Manages verification pipeline for remediation execution.
 * Implements 7-gate verification as specified in VXC-180.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VerificationService {

    private final VerificationResultRepository verificationResultRepository;
    private final PlanRepository planRepository;
    private final RemediationRepository remediationRepository;
    private final ExecutionSandboxService sandboxService;
    private final ObjectMapper objectMapper;
    private final MetricsService metricsService;

    /**
     * Verification status constants.
     */
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_PASSED = "PASSED";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_SUCCESS = "SUCCESS";
    /**
     * Gate 6 only: the target project declares no static-analysis tool, so
     * the gate does not apply. Counts as passed in allGatesPassed().
     */
    public static final String STATUS_NOT_APPLICABLE = "NOT_APPLICABLE";

    /**
     * Runs the full verification pipeline for a remediation.
     *
     * @param remediationId the remediation ID
     * @param containerId the container ID
     * @param workspacePath the workspace path
     * @return the VerificationResult
     */
    @Transactional
    public VerificationResult verifyRemediation(Long remediationId, String containerId, String workspacePath) {
        log.info("Starting verification pipeline for remediation ID {}", remediationId);
        metricsService.recordVerification("started");

        long startTime = System.currentTimeMillis();

        Remediation remediation = remediationRepository.findById(remediationId)
                .orElseThrow(() -> new IllegalArgumentException("Remediation not found: " + remediationId));

        Plan plan = planRepository.findById(remediation.getPlan().getId())
                .orElseThrow(() -> new IllegalArgumentException("Plan not found: " + remediation.getPlan().getId()));

        // Create verification result
        VerificationResult result = new VerificationResult();
        // Note: Execution entity is created separately, not linked to Remediation
        // result.setExecution() will be set when Execution is created
        result.setRemediation(remediation);
        result.setStatus(STATUS_PENDING);

        VerificationResult savedResult = verificationResultRepository.save(result);

        try {
            // `verify` executes compilation and tests; explicit quality goals keep static
            // analysis evidence distinct from a successful compilation.
            executeBuildInSandbox(containerId, workspacePath, savedResult);

            // Run all 7 verification gates
            runVerificationGates(plan, workspacePath, savedResult);

            // Determine final status
            if (savedResult.allGatesPassed()) {
                savedResult.markPassed();
                log.info("Verification PASSED for remediation ID {}", remediationId);
            } else {
                savedResult.markFailed(buildFailureReason(savedResult));
                log.warn("Verification FAILED for remediation ID {}", remediationId);
            }

        } catch (Exception e) {
            log.error("Verification error for remediation ID {}: {}", remediationId, e.getMessage(), e);
            savedResult.markFailed("Verification error: " + e.getMessage());
        }

        long duration = System.currentTimeMillis() - startTime;
        metricsService.recordVerificationDuration(savedResult.getStatus(), duration);
        metricsService.recordVerification(savedResult.getStatus());

        return verificationResultRepository.save(savedResult);
    }

    /**
     * Executes mvn clean verify in the sandbox.
     */
    private void executeBuildInSandbox(String containerId, String workspacePath, VerificationResult result) {
        log.info("Executing mvn clean verify in container {}", containerId);
        long startTime = System.currentTimeMillis();

        try {
            // Verification runs the project's own build lifecycle (`mvn clean verify`).
            // No checkstyle/spotbugs goals are appended: forcing them would run the
            // tools with default configuration on projects that never declared them.
            // Gate 6 instead reads the target pom.xml: a project declaring neither
            // tool is NOT-APPLICABLE, and a declared tool must show its plugin
            // execution in this build output to pass.
            String output = sandboxService.executeCommand(containerId, "sh", "-c",
                    "mvn clean verify");
            
            result.setStdout(output);
            result.setExitCode(0);
            
            log.info("Build execution completed");
            metricsService.recordBuildDuration("SUCCESS", System.currentTimeMillis() - startTime);

        } catch (Exception e) {
            log.error("Build execution failed: {}", e.getMessage(), e);
            result.setStderr(e.getMessage());
            result.setExitCode(1);
            metricsService.recordBuildDuration("FAILED", System.currentTimeMillis() - startTime);
            throw new RuntimeException("Build execution failed: " + e.getMessage(), e);
        }
    }

    /**
     * Runs all 7 verification gates.
     */
    private void runVerificationGates(Plan plan, String workspacePath, VerificationResult result) {
        log.info("Running verification gates");

        // Gate 1: Intended files were modified
        result.setIntendedFilesModified(checkIntendedFilesModified(plan, workspacePath));

        // Gate 2: No unauthorized files were modified
        result.setUnauthorizedFilesDetected(checkUnauthorizedFilesModified(plan, workspacePath));

        // Gate 3: Actual diff matches the approved Engineering Plan
        result.setDiffMatchesPlan(checkDiffMatchesPlan(plan, workspacePath));

        // Gate 4: Project compilation/build succeeds
        result.setBuildStatus(checkBuildStatus(result));

        // Gate 5: Tests pass
        result.setTestStatus(checkTestStatus(result));

        // Gate 6: Required static analysis passes
        result.setStaticAnalysisStatus(checkStaticAnalysisStatus(result, workspacePath));

        // Gate 7: No unexpected repository modifications exist
        result.setUnexpectedModifications(checkUnexpectedModifications(plan, workspacePath));

        log.info("Verification gates completed");
    }

    /**
     * Gate 1: Check that intended files were modified.
     */
    private boolean checkIntendedFilesModified(Plan plan, String workspacePath) {
        log.info("Checking Gate 1: Intended files modified");

        try {
            List<String> affectedFiles = extractAffectedFiles(plan);
            Set<String> changedFiles = changedFiles(workspacePath);
            if (affectedFiles.isEmpty() || changedFiles.isEmpty()) {
                return false;
            }
            // Every plan target must be represented in the actual working-tree diff.
            for (String file : affectedFiles) {
                if (!changedFiles.contains(file)) {
                    log.warn("Intended file was not modified: {}", file);
                    return false;
                }
            }

            log.info("Gate 1 PASSED: All intended files present");
            return true;

        } catch (Exception e) {
            log.error("Gate 1 check failed: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Gate 2: Check that no unauthorized files were modified.
     */
    private boolean checkUnauthorizedFilesModified(Plan plan, String workspacePath) {
        log.info("Checking Gate 2: No unauthorized files modified");

        try {
            Map<String, Object> scopeBoundaries = extractScopeBoundaries(plan);
            List<String> disallowedFiles = (List<String>) scopeBoundaries.getOrDefault("disallowedFiles", List.of());
            boolean unauthorized = changedFiles(workspacePath).stream().anyMatch(disallowedFiles::contains);
            if (unauthorized) {
                log.warn("Gate 2 FAILED: a disallowed file was modified");
            }
            return unauthorized;

        } catch (Exception e) {
            log.error("Gate 2 check failed: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Gate 3: Check that actual diff matches the approved plan.
     */
    private boolean checkDiffMatchesPlan(Plan plan, String workspacePath) {
        log.info("Checking Gate 3: Diff matches plan");

        try {
            Set<String> changed = changedFiles(workspacePath);
            List<String> allowed = allowedFiles(plan);
            boolean matches = !changed.isEmpty() && changed.stream().allMatch(allowed::contains)
                    && extractAffectedFiles(plan).stream().allMatch(changed::contains);
            if (!matches) {
                log.warn("Gate 3 FAILED: changed files do not match approved plan scope: {}", changed);
            }
            return matches;

        } catch (Exception e) {
            log.error("Gate 3 check failed: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Gate 4: Check that build succeeded.
     */
    private String checkBuildStatus(VerificationResult result) {
        log.info("Checking Gate 4: Build status");

        try {
            // Parse stdout for build success/failure
            if (result.getStdout() != null && result.getStdout().contains("BUILD SUCCESS")) {
                log.info("Gate 4 PASSED: Build succeeded");
                return STATUS_SUCCESS;
            } else if (result.getStdout() != null && result.getStdout().contains("BUILD FAILURE")) {
                log.warn("Gate 4 FAILED: Build failed");
                return "FAILURE";
            } else {
                // Check exit code
                if (result.getExitCode() != null && result.getExitCode() == 0) {
                    log.info("Gate 4 PASSED: Build succeeded (exit code 0)");
                    return STATUS_SUCCESS;
                } else {
                    log.warn("Gate 4 FAILED: Build failed (exit code non-zero)");
                    return "FAILURE";
                }
            }

        } catch (Exception e) {
            log.error("Gate 4 check failed: {}", e.getMessage());
            return "ERROR";
        }
    }

    /**
     * Gate 5: Check that tests actually ran and passed. Parses the Surefire
     * aggregate from the build output — independent of gate 4, so tests that
     * passed while a later build step failed still count as passed, and a
     * BUILD SUCCESS with no tests run does not.
     */
    private String checkTestStatus(VerificationResult result) {
        log.info("Checking Gate 5: Test status");

        try {
            VerificationGateChecks.SurefireSummary summary =
                    VerificationGateChecks.parseSurefireSummary(result.getStdout());
            if (summary == null) {
                log.warn("Gate 5 FAILED: no Surefire \"Tests run:\" line in build output — no tests ran");
                return STATUS_FAILED;
            }
            if (!VerificationGateChecks.surefirePassed(summary)) {
                log.warn("Gate 5 FAILED: Tests run: {}, Failures: {}, Errors: {}, Skipped: {}",
                        summary.testsRun(), summary.failures(), summary.errors(), summary.skipped());
                return STATUS_FAILED;
            }
            log.info("Gate 5 PASSED: Surefire ran {} test(s), 0 failures, 0 errors",
                    summary.testsRun() - summary.skipped());
            return STATUS_PASSED;

        } catch (Exception e) {
            log.error("Gate 5 check failed: {}", e.getMessage());
            return "ERROR";
        }
    }

    /**
     * Gate 6: Check that static analysis passed. Passes only when a tool the
     * target project declares (checkstyle and/or SpotBugs in its pom.xml)
     * actually executed in the sandbox build and the build succeeded. When
     * the project declares neither tool the gate is NOT-APPLICABLE instead of
     * passing on BUILD SUCCESS.
     */
    private String checkStaticAnalysisStatus(VerificationResult result, String workspacePath) {
        log.info("Checking Gate 6: Static analysis status");

        try {
            String pomXml = readTargetPom(workspacePath);
            String status = VerificationGateChecks.evaluateStaticAnalysisStatus(
                    result.getStdout(), pomXml, result.getBuildStatus());
            if (STATUS_PASSED.equals(status)) {
                log.info("Gate 6 PASSED: declared static analysis ran in the sandbox build: {}",
                        String.join(", ", VerificationGateChecks.declaredStaticAnalysisTools(pomXml)));
            } else if (STATUS_NOT_APPLICABLE.equals(status)) {
                log.info("Gate 6 NOT-APPLICABLE: target project declares neither checkstyle nor SpotBugs; no static analysis ran");
            } else {
                List<String> notRun = VerificationGateChecks.staticAnalysisToolsNotRun(
                        result.getStdout(), VerificationGateChecks.declaredStaticAnalysisTools(pomXml));
                if (!notRun.isEmpty()) {
                    log.warn("Gate 6 FAILED: declared but did not run in the sandbox build: {}",
                            String.join(", ", notRun));
                } else {
                    log.warn("Gate 6 FAILED: static analysis ran but the build did not succeed");
                }
            }
            return status;

        } catch (Exception e) {
            log.error("Gate 6 check failed: {}", e.getMessage());
            return "ERROR";
        }
    }

    /**
     * Reads the target project's pom.xml from the workspace. A missing or
     * unreadable pom means the project declares no Maven static-analysis
     * tool, so gate 6 treats it as NOT-APPLICABLE rather than failing.
     */
    private String readTargetPom(String workspacePath) {
        if (workspacePath == null || workspacePath.isBlank()) {
            return null;
        }
        try {
            Path pom = Paths.get(workspacePath, "pom.xml");
            return Files.isRegularFile(pom) ? Files.readString(pom) : null;
        } catch (Exception e) {
            log.warn("Gate 6: could not read target pom.xml: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Gate 7: Check that no unexpected modifications exist.
     */
    private boolean checkUnexpectedModifications(Plan plan, String workspacePath) {
        log.info("Checking Gate 7: No unexpected modifications");

        try {
            Set<String> changed = changedFiles(workspacePath);
            List<String> allowed = allowedFiles(plan);
            return changed.stream().anyMatch(file -> !allowed.contains(file));

        } catch (Exception e) {
            log.error("Gate 7 check failed: {}", e.getMessage());
            return false;
        }
    }

    private Set<String> changedFiles(String workspacePath) throws Exception {
        return GitWorkspaceChanges.changedFiles(workspacePath);
    }

    /**
     * Single source of truth for the files a remediation is allowed to touch:
     * the plan's scopeBoundaries.allowedFiles, falling back to affectedFiles.
     * Gates 3 and 7 must agree on this set.
     */
    private List<String> allowedFiles(Plan plan) {
        Map<String, Object> scope = extractScopeBoundaries(plan);
        Object allowed = scope.get("allowedFiles");
        if (allowed instanceof List<?> list && !list.isEmpty()) {
            return list.stream().map(String::valueOf).toList();
        }
        return extractAffectedFiles(plan);
    }

    /**
     * Builds a failure reason string.
     */
    private String buildFailureReason(VerificationResult result) {
        StringBuilder reason = new StringBuilder("Verification failed: ");

        if (!result.getIntendedFilesModified()) {
            reason.append("Gate 1 (intended files) failed. ");
        }
        if (result.getUnauthorizedFilesDetected()) {
            reason.append("Gate 2 (unauthorized files) failed. ");
        }
        if (!result.getDiffMatchesPlan()) {
            reason.append("Gate 3 (diff matches plan) failed. ");
        }
        if (!STATUS_SUCCESS.equals(result.getBuildStatus())) {
            reason.append("Gate 4 (build) failed. ");
        }
        if (!STATUS_PASSED.equals(result.getTestStatus())) {
            reason.append("Gate 5 (tests) failed. ");
        }
        if (!STATUS_PASSED.equals(result.getStaticAnalysisStatus())
                && !STATUS_NOT_APPLICABLE.equals(result.getStaticAnalysisStatus())) {
            reason.append("Gate 6 (static analysis) failed. ");
        }
        if (result.getUnexpectedModifications()) {
            reason.append("Gate 7 (unexpected modifications) failed. ");
        }

        return reason.toString();
    }

    /**
     * Extracts affected files from plan.
     */
    private List<String> extractAffectedFiles(Plan plan) {
        try {
            if (plan.getAffectedFiles() != null && !plan.getAffectedFiles().isBlank()) {
                return objectMapper.readValue(plan.getAffectedFiles(), List.class);
            }
        } catch (Exception e) {
            log.error("Failed to parse affected files: {}", e.getMessage());
        }
        return List.of();
    }

    /**
     * Extracts scope boundaries from plan.
     */
    private Map<String, Object> extractScopeBoundaries(Plan plan) {
        try {
            if (plan.getScopeBoundaries() != null && !plan.getScopeBoundaries().isBlank()) {
                return objectMapper.readValue(plan.getScopeBoundaries(), Map.class);
            }
        } catch (Exception e) {
            log.error("Failed to parse scope boundaries: {}", e.getMessage());
        }
        return Map.of();
    }

    /**
     * Gets verification result by execution ID.
     */
    @Transactional(readOnly = true)
    public VerificationResult getVerificationResultByExecutionId(Long executionId) {
        return verificationResultRepository.findTopByExecutionIdOrderByCreatedAtDesc(executionId).orElse(null);
    }
}
