package com.example.Jark.service;

import com.example.Jark.entity.VerificationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VerificationServiceTest {

    private VerificationResult result;

    @BeforeEach
    void setUp() {
        result = new VerificationResult();
        result.setStatus(VerificationService.STATUS_PENDING);
    }

    @Test
    void testAllGatesPassed_AllTrue() {
        result.setIntendedFilesModified(true);
        result.setUnauthorizedFilesDetected(false);
        result.setDiffMatchesPlan(true);
        result.setBuildStatus(VerificationService.STATUS_SUCCESS);
        result.setTestStatus(VerificationService.STATUS_PASSED);
        result.setStaticAnalysisStatus(VerificationService.STATUS_PASSED);
        result.setUnexpectedModifications(false);

        assertTrue(result.allGatesPassed());
    }

    @Test
    void testAllGatesPassed_Gate1False() {
        result.setIntendedFilesModified(false);
        result.setUnauthorizedFilesDetected(false);
        result.setDiffMatchesPlan(true);
        result.setBuildStatus(VerificationService.STATUS_SUCCESS);
        result.setTestStatus(VerificationService.STATUS_PASSED);
        result.setStaticAnalysisStatus(VerificationService.STATUS_PASSED);
        result.setUnexpectedModifications(false);

        assertFalse(result.allGatesPassed());
    }

    @Test
    void testAllGatesPassed_Gate2True() {
        result.setIntendedFilesModified(true);
        result.setUnauthorizedFilesDetected(true);
        result.setDiffMatchesPlan(true);
        result.setBuildStatus(VerificationService.STATUS_SUCCESS);
        result.setTestStatus(VerificationService.STATUS_PASSED);
        result.setStaticAnalysisStatus(VerificationService.STATUS_PASSED);
        result.setUnexpectedModifications(false);

        assertFalse(result.allGatesPassed());
    }

    @Test
    void testAllGatesPassed_Gate3False() {
        result.setIntendedFilesModified(true);
        result.setUnauthorizedFilesDetected(false);
        result.setDiffMatchesPlan(false);
        result.setBuildStatus(VerificationService.STATUS_SUCCESS);
        result.setTestStatus(VerificationService.STATUS_PASSED);
        result.setStaticAnalysisStatus(VerificationService.STATUS_PASSED);
        result.setUnexpectedModifications(false);

        assertFalse(result.allGatesPassed());
    }

    @Test
    void testAllGatesPassed_Gate4Failed() {
        result.setIntendedFilesModified(true);
        result.setUnauthorizedFilesDetected(false);
        result.setDiffMatchesPlan(true);
        result.setBuildStatus("FAILURE");
        result.setTestStatus(VerificationService.STATUS_PASSED);
        result.setStaticAnalysisStatus(VerificationService.STATUS_PASSED);
        result.setUnexpectedModifications(false);

        assertFalse(result.allGatesPassed());
    }

    @Test
    void testAllGatesPassed_Gate5Failed() {
        result.setIntendedFilesModified(true);
        result.setUnauthorizedFilesDetected(false);
        result.setDiffMatchesPlan(true);
        result.setBuildStatus(VerificationService.STATUS_SUCCESS);
        result.setTestStatus("FAILED");
        result.setStaticAnalysisStatus(VerificationService.STATUS_PASSED);
        result.setUnexpectedModifications(false);

        assertFalse(result.allGatesPassed());
    }

    @Test
    void testAllGatesPassed_Gate6Failed() {
        result.setIntendedFilesModified(true);
        result.setUnauthorizedFilesDetected(false);
        result.setDiffMatchesPlan(true);
        result.setBuildStatus(VerificationService.STATUS_SUCCESS);
        result.setTestStatus(VerificationService.STATUS_PASSED);
        result.setStaticAnalysisStatus("FAILED");
        result.setUnexpectedModifications(false);

        assertFalse(result.allGatesPassed());
    }

    @Test
    void testAllGatesPassed_Gate7True() {
        result.setIntendedFilesModified(true);
        result.setUnauthorizedFilesDetected(false);
        result.setDiffMatchesPlan(true);
        result.setBuildStatus(VerificationService.STATUS_SUCCESS);
        result.setTestStatus(VerificationService.STATUS_PASSED);
        result.setStaticAnalysisStatus(VerificationService.STATUS_PASSED);
        result.setUnexpectedModifications(true);

        assertFalse(result.allGatesPassed());
    }

    @Test
    void testMarkPassed() {
        result.markPassed();

        assertEquals(VerificationService.STATUS_PASSED, result.getStatus());
        assertNotNull(result.getVerifiedAt());
    }

    @Test
    void testMarkFailed() {
        String reason = "Gate 4 failed";
        result.markFailed(reason);

        assertEquals(VerificationService.STATUS_FAILED, result.getStatus());
        assertEquals(reason, result.getVerificationLog());
        assertNotNull(result.getVerifiedAt());
    }

    @Test
    void testStatusConstants() {
        assertEquals("PENDING", VerificationService.STATUS_PENDING);
        assertEquals("PASSED", VerificationService.STATUS_PASSED);
        assertEquals("FAILED", VerificationService.STATUS_FAILED);
        assertEquals("SUCCESS", VerificationService.STATUS_SUCCESS);
        assertEquals("NOT_APPLICABLE", VerificationService.STATUS_NOT_APPLICABLE);
    }

    @Test
    void testAllGatesPassed_Gate6NotApplicable() {
        result.setIntendedFilesModified(true);
        result.setUnauthorizedFilesDetected(false);
        result.setDiffMatchesPlan(true);
        result.setBuildStatus(VerificationService.STATUS_SUCCESS);
        result.setTestStatus(VerificationService.STATUS_PASSED);
        result.setStaticAnalysisStatus(VerificationService.STATUS_NOT_APPLICABLE);
        result.setUnexpectedModifications(false);

        assertTrue(result.allGatesPassed());
    }

    // ─── Gate 5: Surefire parsing ────────────────────────────────────────────

    private static final String PASSING_BUILD = """
            [INFO] Running com.example.OrderServiceTest
            [INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.42 s
            [INFO] Running com.example.UserServiceTest
            [INFO] Tests run: 9, Failures: 0, Errors: 0, Skipped: 1, Time elapsed: 1.10 s
            [INFO] Results:
            [INFO] Tests run: 12, Failures: 0, Errors: 0, Skipped: 1
            [INFO] BUILD SUCCESS
            """;

    @Test
    void testGate5_ParsesAggregateSurefireCounts() {
        VerificationGateChecks.SurefireSummary summary =
                VerificationGateChecks.parseSurefireSummary(PASSING_BUILD);

        assertNotNull(summary);
        assertEquals(12, summary.testsRun());
        assertEquals(0, summary.failures());
        assertEquals(0, summary.errors());
        assertEquals(1, summary.skipped());
        assertEquals(VerificationService.STATUS_PASSED,
                VerificationGateChecks.evaluateTestStatus(PASSING_BUILD));
    }

    @Test
    void testGate5_FailsWhenTestsFail() {
        String output = """
                [INFO] Tests run: 5, Failures: 2, Errors: 0, Skipped: 0
                [INFO] BUILD FAILURE
                """;

        assertEquals(VerificationService.STATUS_FAILED,
                VerificationGateChecks.evaluateTestStatus(output));
    }

    @Test
    void testGate5_FailsWhenTestsError() {
        String output = """
                [INFO] Tests run: 5, Failures: 0, Errors: 1, Skipped: 0
                [INFO] BUILD FAILURE
                """;

        assertEquals(VerificationService.STATUS_FAILED,
                VerificationGateChecks.evaluateTestStatus(output));
    }

    @Test
    void testGate5_FailsWhenNoTestsRan() {
        String output = """
                [INFO] No tests to run.
                [INFO] BUILD SUCCESS
                """;

        assertNull(VerificationGateChecks.parseSurefireSummary(output));
        assertEquals(VerificationService.STATUS_FAILED,
                VerificationGateChecks.evaluateTestStatus(output));
    }

    @Test
    void testGate5_FailsWhenZeroTestsRan() {
        String output = """
                [INFO] Tests run: 0, Failures: 0, Errors: 0, Skipped: 0
                [INFO] BUILD SUCCESS
                """;

        assertEquals(VerificationService.STATUS_FAILED,
                VerificationGateChecks.evaluateTestStatus(output));
    }

    @Test
    void testGate5_FailsWhenAllTestsSkipped() {
        String output = """
                [INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 4
                [INFO] BUILD SUCCESS
                """;

        assertEquals(VerificationService.STATUS_FAILED,
                VerificationGateChecks.evaluateTestStatus(output));
    }

    @Test
    void testGate5_PassesWhenSomeTestsRanDespiteSkips() {
        String output = """
                [INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 1
                [INFO] BUILD SUCCESS
                """;

        assertEquals(VerificationService.STATUS_PASSED,
                VerificationGateChecks.evaluateTestStatus(output));
    }

    @Test
    void testGate5_BuildSuccessAloneDoesNotPass() {
        // The old gate passed on BUILD SUCCESS; the new one needs test counts.
        assertEquals(VerificationService.STATUS_FAILED,
                VerificationGateChecks.evaluateTestStatus("[INFO] BUILD SUCCESS\n"));
    }

    // ─── Gate 6: static analysis ─────────────────────────────────────────────

    private static final String POM_WITH_CHECKSTYLE = """
            <project>
              <build><plugins>
                <plugin>
                  <groupId>org.apache.maven.plugins</groupId>
                  <artifactId>maven-checkstyle-plugin</artifactId>
                </plugin>
              </plugins></build>
            </project>
            """;

    private static final String POM_WITH_BOTH = """
            <project>
              <build><plugins>
                <plugin>
                  <groupId>org.apache.maven.plugins</groupId>
                  <artifactId>maven-checkstyle-plugin</artifactId>
                </plugin>
                <plugin>
                  <groupId>com.github.spotbugs</groupId>
                  <artifactId>spotbugs-maven-plugin</artifactId>
                </plugin>
              </plugins></build>
            </project>
            """;

    private static final String POM_WITH_NEITHER = """
            <project>
              <build><plugins>
                <plugin>
                  <groupId>org.apache.maven.plugins</groupId>
                  <artifactId>maven-surefire-plugin</artifactId>
                </plugin>
              </plugins></build>
            </project>
            """;

    @Test
    void testGate6_PassesOnlyWhenCheckstyleActuallyRan() {
        String output = """
                [INFO] --- maven-checkstyle-plugin:3.4.0:check (default) @ demo ---
                [INFO] You have 0 Checkstyle violations.
                [INFO] BUILD SUCCESS
                """;

        assertEquals(VerificationService.STATUS_PASSED,
                VerificationGateChecks.evaluateStaticAnalysisStatus(
                        output, POM_WITH_CHECKSTYLE, VerificationService.STATUS_SUCCESS));
    }

    @Test
    void testGate6_PassesOnlyWhenSpotbugsActuallyRan() {
        String pom = """
                <project>
                  <build><plugins>
                    <plugin>
                      <groupId>com.github.spotbugs</groupId>
                      <artifactId>spotbugs-maven-plugin</artifactId>
                    </plugin>
                  </plugins></build>
                </project>
                """;
        String output = """
                [INFO] --- spotbugs-maven-plugin:4.8.6.2:check (default) @ demo ---
                [INFO] BUILD SUCCESS
                """;

        assertEquals(VerificationService.STATUS_PASSED,
                VerificationGateChecks.evaluateStaticAnalysisStatus(
                        output, pom, VerificationService.STATUS_SUCCESS));
    }

    @Test
    void testGate6_FailsWhenDeclaredToolDidNotRun() {
        String output = "[INFO] BUILD SUCCESS\n";

        assertEquals(VerificationService.STATUS_FAILED,
                VerificationGateChecks.evaluateStaticAnalysisStatus(
                        output, POM_WITH_CHECKSTYLE, VerificationService.STATUS_SUCCESS));
    }

    @Test
    void testGate6_FailsWhenOnlyOneOfTwoDeclaredToolsRan() {
        String output = """
                [INFO] --- maven-checkstyle-plugin:3.4.0:check (default) @ demo ---
                [INFO] You have 0 Checkstyle violations.
                [INFO] BUILD SUCCESS
                """;

        assertEquals(VerificationService.STATUS_FAILED,
                VerificationGateChecks.evaluateStaticAnalysisStatus(
                        output, POM_WITH_BOTH, VerificationService.STATUS_SUCCESS));
    }

    @Test
    void testGate6_FailsWhenToolRanButBuildFailed() {
        String output = """
                [INFO] --- maven-checkstyle-plugin:3.4.0:check (default) @ demo ---
                [INFO] BUILD FAILURE
                """;

        assertEquals(VerificationService.STATUS_FAILED,
                VerificationGateChecks.evaluateStaticAnalysisStatus(
                        output, POM_WITH_CHECKSTYLE, "FAILURE"));
    }

    @Test
    void testGate6_NotApplicableWhenProjectDeclaresNeitherTool() {
        String output = """
                [INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
                [INFO] BUILD SUCCESS
                """;

        assertEquals(VerificationService.STATUS_NOT_APPLICABLE,
                VerificationGateChecks.evaluateStaticAnalysisStatus(
                        output, POM_WITH_NEITHER, VerificationService.STATUS_SUCCESS));
    }

    @Test
    void testGate6_NotApplicableWhenNoPom() {
        assertEquals(VerificationService.STATUS_NOT_APPLICABLE,
                VerificationGateChecks.evaluateStaticAnalysisStatus(
                        "[INFO] BUILD SUCCESS\n", null, VerificationService.STATUS_SUCCESS));
    }

    @Test
    void testGate6_BuildSuccessAloneDoesNotPass() {
        // The old gate passed on BUILD SUCCESS; the new one needs run evidence.
        assertEquals(VerificationService.STATUS_FAILED,
                VerificationGateChecks.evaluateStaticAnalysisStatus(
                        "[INFO] BUILD SUCCESS\n", POM_WITH_CHECKSTYLE, VerificationService.STATUS_SUCCESS));
    }

    @Test
    void testDefaultValues() {
        VerificationResult newResult = new VerificationResult();

        assertEquals("PENDING", newResult.getStatus());
        assertFalse(newResult.getIntendedFilesModified());
        assertFalse(newResult.getUnauthorizedFilesDetected());
        assertFalse(newResult.getDiffMatchesPlan());
        assertEquals(0, newResult.getTotalFilesModified());
        assertFalse(newResult.getUnexpectedModifications());
    }
}
