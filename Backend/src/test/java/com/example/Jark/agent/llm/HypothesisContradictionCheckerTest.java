package com.example.Jark.agent.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.Jark.agent.llm.HypothesisContradictionChecker.ContradictionFinding;
import com.example.Jark.agent.llm.dto.ModelDiagnosis;
import com.example.Jark.entity.Hypothesis;
import com.example.Jark.evidence.model.EvidenceItem;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Verifies the deterministic contradiction checks: what the code catches,
 * what it leaves alone, and the edge cases. No LLM, no network — the checker
 * works only on the hypotheses' structured diagnoses and collected evidence.
 */
class HypothesisContradictionCheckerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final HypothesisContradictionChecker checker =
            new HypothesisContradictionChecker(new ObjectMapper());

    private static ModelDiagnosis diagnosis(String rootCause, List<String> files,
                                            List<String> availableEvidence) {
        return new ModelDiagnosis("h1", rootCause, "explanation", files,
                List.of(), availableEvidence, List.of(), null, "fix", 0.9,
                List.of(), List.of());
    }

    private static Hypothesis hypothesis(String key, String origin, ModelDiagnosis diagnosis) {
        Hypothesis hypothesis = new Hypothesis();
        hypothesis.setHypothesisKey(key);
        hypothesis.setOriginModelId(origin);
        hypothesis.setOriginModelName(origin + "-model");
        hypothesis.setDiagnosis(MAPPER.convertValue(diagnosis, Map.class));
        hypothesis.setStatus(Hypothesis.STATUS_PROPOSED);
        return hypothesis;
    }

    @Test
    void mutuallyExclusiveClaimsOnSameLocationAreCaught() {
        Hypothesis missing = hypothesis("key-a", "model-a",
                diagnosis("Missing @PreAuthorize on deleteUser",
                        List.of("UserController.java"), List.of()));
        Hypothesis wrong = hypothesis("key-b", "model-b",
                diagnosis("@PreAuthorize on deleteUser has the wrong role",
                        List.of("UserController.java"), List.of()));

        List<ContradictionFinding> findings = checker.check(List.of(missing, wrong), List.of());

        assertEquals(1, findings.size());
        assertEquals("MUTUALLY_EXCLUSIVE_CLAIMS", findings.get(0).checkId());
        assertEquals("HIGH", findings.get(0).severity());
        assertEquals(List.of("key-a", "key-b"), findings.get(0).hypothesisKeys());
        assertTrue(findings.get(0).description().contains("@preauthorize"));
    }

    @Test
    void mutuallyExclusiveClaimsMatchAcrossPathPrefixesAndSymbols() {
        Hypothesis missing = hypothesis("key-a", "model-a",
                diagnosis("Missing @Transactional on placeOrder",
                        List.of("src/main/java/com/example/OrderService.java"), List.of()));
        Hypothesis wrong = hypothesis("key-b", "model-b",
                diagnosis("The @Transactional annotation on OrderService#placeOrder is misconfigured",
                        List.of("com.example.OrderService#placeOrder"), List.of()));

        List<ContradictionFinding> findings = checker.check(List.of(missing, wrong), List.of());

        assertEquals(1, findings.size());
        assertEquals("MUTUALLY_EXCLUSIVE_CLAIMS", findings.get(0).checkId());
    }

    @Test
    void agreeingClaimsAreNotFlagged() {
        Hypothesis first = hypothesis("key-a", "model-a",
                diagnosis("Missing @PreAuthorize on deleteUser",
                        List.of("UserController.java"), List.of()));
        Hypothesis second = hypothesis("key-b", "model-b",
                diagnosis("No @PreAuthorize annotation is present on deleteUser",
                        List.of("UserController.java"), List.of()));

        assertTrue(checker.check(List.of(first, second), List.of()).isEmpty());
    }

    @Test
    void contradictoryClaimsAtDifferentLocationsAreNotFlagged() {
        Hypothesis missing = hypothesis("key-a", "model-a",
                diagnosis("Missing @PreAuthorize on deleteUser",
                        List.of("UserController.java"), List.of()));
        Hypothesis wrong = hypothesis("key-b", "model-b",
                diagnosis("@PreAuthorize on createOrder has the wrong role",
                        List.of("OrderController.java"), List.of()));

        assertTrue(checker.check(List.of(missing, wrong), List.of()).isEmpty());
    }

    @Test
    void locationContradictedByCollectedEvidenceIsCaught() {
        Hypothesis hypothesis = hypothesis("key-a", "model-a",
                diagnosis("Missing @PreAuthorize on deleteUser",
                        List.of("UserService.java"), List.of()));
        EvidenceItem evidence = EvidenceItem.fileContent("index",
                "UserService.java not found in repository index", "UserService.java", null);

        List<ContradictionFinding> findings =
                checker.check(List.of(hypothesis), List.of(evidence));

        assertEquals(1, findings.size());
        assertEquals("LOCATION_CONTRADICTED_BY_EVIDENCE", findings.get(0).checkId());
        assertEquals("MEDIUM", findings.get(0).severity());
        assertEquals(List.of("key-a"), findings.get(0).hypothesisKeys());
    }

    @Test
    void locationContradictedByAnotherModelsEvidenceIsCaught() {
        Hypothesis claimer = hypothesis("key-a", "model-a",
                diagnosis("Missing @PreAuthorize on deleteUser",
                        List.of("UserController.java"), List.of()));
        Hypothesis witness = hypothesis("key-b", "model-b",
                diagnosis("SecurityConfig permits all delete mappings",
                        List.of("SecurityConfig.java"),
                        List.of("UserController.java does not exist in this module")));

        List<ContradictionFinding> findings =
                checker.check(List.of(claimer, witness), List.of());

        assertEquals(1, findings.size());
        assertEquals("LOCATION_CONTRADICTED_BY_EVIDENCE", findings.get(0).checkId());
        assertEquals(List.of("key-a"), findings.get(0).hypothesisKeys());
    }

    @Test
    void evidenceThatDoesNotNameTheLocationIsNotFlagged() {
        Hypothesis hypothesis = hypothesis("key-a", "model-a",
                diagnosis("Missing @PreAuthorize on deleteUser",
                        List.of("UserController.java"), List.of()));
        EvidenceItem evidence = EvidenceItem.fileContent("index",
                "SomeOtherFile.java not found in repository index", "SomeOtherFile.java", null);

        assertTrue(checker.check(List.of(hypothesis), List.of(evidence)).isEmpty());
    }

    @Test
    void selfContradictoryHypothesisIsCaught() {
        Hypothesis hypothesis = hypothesis("key-a", "model-a",
                diagnosis("Missing @PreAuthorize on deleteUser",
                        List.of("UserController.java"),
                        List.of("@PreAuthorize is present on deleteUser with role ADMIN")));

        List<ContradictionFinding> findings = checker.check(List.of(hypothesis), List.of());

        assertEquals(1, findings.size());
        assertEquals("SELF_CONTRADICTORY_HYPOTHESIS", findings.get(0).checkId());
        assertEquals("MEDIUM", findings.get(0).severity());
    }

    @Test
    void selfConsistentHypothesisIsNotFlagged() {
        Hypothesis hypothesis = hypothesis("key-a", "model-a",
                diagnosis("Missing @PreAuthorize on deleteUser",
                        List.of("UserController.java"),
                        List.of("deleteUser has no method-level annotation in the AST")));

        assertTrue(checker.check(List.of(hypothesis), List.of()).isEmpty());
    }

    @Test
    void edgeCasesProduceNoFindingsAndNoFailures() {
        assertTrue(checker.check(List.of(), List.of()).isEmpty());
        assertTrue(checker.check(null, null).isEmpty());

        Hypothesis nullDiagnosis = new Hypothesis();
        nullDiagnosis.setHypothesisKey("key-null");
        nullDiagnosis.setDiagnosis(null);
        assertTrue(checker.check(List.of(nullDiagnosis), null).isEmpty());

        Hypothesis sparse = hypothesis("key-sparse", "model-a",
                diagnosis(null, null, null));
        assertTrue(checker.check(List.of(sparse), List.of()).isEmpty());

        Hypothesis blankFiles = hypothesis("key-blank", "model-a",
                diagnosis("Missing @PreAuthorize on deleteUser", List.of("  ", null), null));
        assertTrue(checker.check(List.of(blankFiles), List.of()).isEmpty());
    }
}
