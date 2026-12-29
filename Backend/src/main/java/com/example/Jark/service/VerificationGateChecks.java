package com.example.Jark.service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure, directly testable checks behind verification gates 5 (tests) and 6
 * (static analysis). Kept free of Spring and I/O so the parsing rules can be
 * verified without a sandbox: gate 5 parses Surefire counts from Maven
 * output, gate 6 matches declared checkstyle/SpotBugs plugins against the
 * plugin executions actually present in that output.
 */
final class VerificationGateChecks {

    /**
     * Surefire summary line, e.g. {@code Tests run: 12, Failures: 0, Errors: 0, Skipped: 1}.
     * Same shape as ReproductionOutcomeClassifier's pattern, plus the optional
     * Skipped count: a run where every test was skipped ran nothing.
     */
    private static final Pattern SUREFIRE_SUMMARY = Pattern.compile(
            "Tests run:\\s*(\\d+),\\s*Failures:\\s*(\\d+),\\s*Errors:\\s*(\\d+)(?:,\\s*Skipped:\\s*(\\d+))?");

    private VerificationGateChecks() {
    }

    /** Parsed Surefire aggregate: the last {@code Tests run:} line Maven prints. */
    record SurefireSummary(int testsRun, int failures, int errors, int skipped) {
    }

    /**
     * Parses the Surefire aggregate from Maven output. Surefire prints one
     * {@code Tests run:} line per test class, then the run summary — the last
     * match is the total, as in ReproductionOutcomeClassifier.
     *
     * @return the aggregate summary, or null when no test results are present
     */
    static SurefireSummary parseSurefireSummary(String stdout) {
        if (stdout == null) {
            return null;
        }
        Matcher matcher = SUREFIRE_SUMMARY.matcher(stdout);
        SurefireSummary last = null;
        while (matcher.find()) {
            int skipped = matcher.group(4) == null ? 0 : Integer.parseInt(matcher.group(4));
            last = new SurefireSummary(Integer.parseInt(matcher.group(1)),
                    Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(3)), skipped);
        }
        return last;
    }

    /** True only when at least one test executed and none failed or errored. */
    static boolean surefirePassed(SurefireSummary summary) {
        return summary.testsRun() - summary.skipped() > 0
                && summary.failures() == 0 && summary.errors() == 0;
    }

    /** Gate 5 as a pure function of the build output. */
    static String evaluateTestStatus(String stdout) {
        SurefireSummary summary = parseSurefireSummary(stdout);
        return summary != null && surefirePassed(summary)
                ? VerificationService.STATUS_PASSED : VerificationService.STATUS_FAILED;
    }

    /** Tools the target project declares in its pom: "checkstyle" and/or "spotbugs". */
    static List<String> declaredStaticAnalysisTools(String pomXml) {
        List<String> tools = new ArrayList<>();
        if (pomXml == null) {
            return tools;
        }
        if (pomXml.contains("maven-checkstyle-plugin")) {
            tools.add("checkstyle");
        }
        if (pomXml.contains("spotbugs-maven-plugin")) {
            tools.add("spotbugs");
        }
        return tools;
    }

    /** Declared tools with no plugin execution in the build output. */
    static List<String> staticAnalysisToolsNotRun(String stdout, List<String> declared) {
        String output = stdout == null ? "" : stdout;
        List<String> notRun = new ArrayList<>();
        for (String tool : declared) {
            String marker = "checkstyle".equals(tool) ? "maven-checkstyle-plugin" : "spotbugs-maven-plugin";
            if (!output.contains(marker)) {
                notRun.add(tool);
            }
        }
        return notRun;
    }

    /** Gate 6 as a pure function of the build output, the target pom and the gate 4 build status. */
    static String evaluateStaticAnalysisStatus(String stdout, String pomXml, String buildStatus) {
        List<String> declared = declaredStaticAnalysisTools(pomXml);
        if (declared.isEmpty()) {
            return VerificationService.STATUS_NOT_APPLICABLE;
        }
        if (!staticAnalysisToolsNotRun(stdout, declared).isEmpty()) {
            return VerificationService.STATUS_FAILED;
        }
        return VerificationService.STATUS_SUCCESS.equals(buildStatus)
                ? VerificationService.STATUS_PASSED : VerificationService.STATUS_FAILED;
    }
}
