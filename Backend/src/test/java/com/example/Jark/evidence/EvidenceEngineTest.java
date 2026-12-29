package com.example.Jark.evidence;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.mockito.ArgumentMatchers.any;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;

import com.example.Jark.entity.CodeRepository;
import com.example.Jark.entity.Evidence;
import com.example.Jark.entity.Finding;
import com.example.Jark.entity.Investigation;
import com.example.Jark.evidence.model.EvidenceItem;
import com.example.Jark.evidence.model.LineRange;
import com.example.Jark.evidence.model.StructuredFinding;
import com.example.Jark.evidence.service.EvidenceEngine;
import com.example.Jark.evidence.service.FindingSchemaValidator;
import com.example.Jark.repository.EvidenceRepository;
import com.example.Jark.repository.FindingRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Test EvidenceEngine schema generation and evidence creation.
 */
@ExtendWith(MockitoExtension.class)
class EvidenceEngineTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private FindingRepository findingRepository;

    @Mock
    private EvidenceRepository evidenceRepository;

    private EvidenceEngine evidenceEngine;

    @BeforeEach
    void setUp() {
        evidenceEngine = new EvidenceEngine(
                findingRepository,
                evidenceRepository,
                new FindingSchemaValidator(objectMapper),
                objectMapper);
    }

    @Test
    void structuredFinding_record_hasRequiredFields() {
        // Arrange
        StructuredFinding finding = StructuredFinding.builder()
                .repositoryId(1L)
                .filePath("src/main/java/com/example/UserController.java")
                .lineRange(10, 50)
                .targetClass("UserController")
                .targetMethod("deleteUser")
                .issueType("SECURITY")
                .severity("HIGH")
                .title("Missing @PreAuthorize on deleteUser")
                .description("The deleteUser endpoint lacks authorization")
                .evidenceSource("AST")
                .validationStatus("PENDING_VALIDATION")
                .build();

        // Assert
        assertEquals(1L, finding.repositoryId());
        assertEquals("src/main/java/com/example/UserController.java", finding.filePath());
        assertEquals(LineRange.of(10, 50), finding.lineRange());
        assertEquals("UserController", finding.targetClass());
        assertEquals("deleteUser", finding.targetMethod());
        assertEquals("SECURITY", finding.issueType());
        assertEquals("HIGH", finding.severity());
        assertEquals("Missing @PreAuthorize on deleteUser", finding.title());
        assertEquals("The deleteUser endpoint lacks authorization", finding.description());
        assertEquals("AST", finding.evidenceSource());
        assertEquals("PENDING_VALIDATION", finding.validationStatus());
    }

    @Test
    void structuredFinding_defaultValues() {
        // Arrange
        StructuredFinding finding = StructuredFinding.builder()
                .repositoryId(1L)
                .filePath("src/main/java/Test.java")
                .targetClass("TestClass")
                .issueType("VALIDATION")
                .build();

        // Assert - should have defaults
        assertEquals("MEDIUM", finding.severity());
        assertEquals("PENDING_VALIDATION", finding.validationStatus());
        assertNotNull(finding.evidenceReferences());
        assertTrue(finding.evidenceReferences().isEmpty());
    }

    @Test
    void evidenceItem_astClassEvidence_hasRequiredFields() {
        // Act
        EvidenceItem evidence = EvidenceItem.astNode("AST", "Class definition found", "CLASS", 
                LineRange.of(10, 50), Map.of("className", "UserController"));

        // Assert
        assertEquals("AST", evidence.source());
        assertEquals("Class definition found", evidence.content());
        assertEquals("AST_NODE", evidence.evidenceType());
        assertEquals(1.0, evidence.confidenceScore());
        assertNotNull(evidence.metadata());
        assertTrue(evidence.metadata().containsKey("nodeType"));
        assertEquals("CLASS", evidence.metadata().get("nodeType"));
    }

    @Test
    void evidenceItem_ragChunkEvidence_hasRequiredFields() {
        // Act
        EvidenceItem evidence = EvidenceItem.ragChunk("RAG", "This is a code chunk about user authentication", 0.85, 
                Map.of("filePath", "src/main/java/AuthService.java"));

        // Assert
        assertEquals("RAG", evidence.source());
        assertEquals("This is a code chunk about user authentication", evidence.content());
        assertEquals(0.85, evidence.confidenceScore());
        assertEquals("RAG_CHUNK", evidence.evidenceType());
        assertNotNull(evidence.metadata());
        assertTrue(evidence.metadata().containsKey("similarityScore"));
    }

    @Test
    void evidenceItem_graphEdgeEvidence_hasRequiredFields() {
        // Act
        EvidenceItem evidence = EvidenceItem.graphEdge("GRAPH", "User -> Order dependency", 
                "DEPENDS_ON", "UserService", "OrderService");

        // Assert
        assertEquals("GRAPH", evidence.source());
        assertEquals("User -> Order dependency", evidence.content());
        assertEquals("GRAPH_EDGE", evidence.evidenceType());
        assertNotNull(evidence.metadata());
        assertTrue(evidence.metadata().containsKey("edgeType"));
        assertEquals("DEPENDS_ON", evidence.metadata().get("edgeType"));
    }

    @Test
    void structuredFinding_withEvidenceReferences() {
        // Arrange
        EvidenceItem evidence1 = EvidenceItem.astNode("AST", "Class found", "CLASS", 
                LineRange.of(10, 50), Map.of());
        EvidenceItem evidence2 = EvidenceItem.ragChunk("RAG", "Semantic context", 0.9, Map.of());

        StructuredFinding finding = StructuredFinding.builder()
                .repositoryId(1L)
                .filePath("src/main/java/Test.java")
                .targetClass("TestClass")
                .issueType("SECURITY")
                .evidenceReferences(List.of(evidence1, evidence2))
                .build();

        // Assert
        assertNotNull(finding.evidenceReferences());
        assertEquals(2, finding.evidenceReferences().size());
        assertEquals("AST", finding.evidenceReferences().get(0).source());
        assertEquals("RAG", finding.evidenceReferences().get(1).source());
    }

    @Test
    void lineRange_record_validation() {
        // Arrange
        LineRange lineRange = LineRange.of(10, 50);

        // Assert
        assertEquals(10, lineRange.startLine());
        assertEquals(50, lineRange.endLine());
        assertEquals("10-50", lineRange.toString());
    }

    @Test
    void lineRange_invalidRange_throwsException() {
        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            LineRange.of(50, 10); // start > end
        });
    }

    @Test
    void structuredFinding_jsonSerialization_roundTrip() throws Exception {
        StructuredFinding finding = validStructuredFinding();

        String json = objectMapper.writeValueAsString(finding);
        StructuredFinding restored = objectMapper.readValue(json, StructuredFinding.class);

        assertEquals(finding, restored);
        assertEquals(finding.evidenceReferences(), restored.evidenceReferences());
        assertEquals(finding.lineRange(), restored.lineRange());
    }

    @Test
    void recordFinding_persistsFindingAndEvidenceWithJsonMetadata() throws Exception {
        Investigation investigation = new Investigation();
        investigation.setId(1L);
        CodeRepository repository = new CodeRepository();
        repository.setId(1L);
        investigation.setRepository(repository);

        StructuredFinding structured = validStructuredFinding();

        when(findingRepository.save(any(Finding.class))).thenAnswer(invocation -> {
            Finding saved = invocation.getArgument(0);
            saved.setId(10L);
            return saved;
        });
        when(evidenceRepository.save(any(Evidence.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Finding savedFinding = evidenceEngine.recordFinding(investigation, structured);

        assertEquals(10L, savedFinding.getId());
        assertEquals("UserController", savedFinding.getClassName());
        assertEquals("deleteUser", savedFinding.getMethodName());
        assertEquals("10-50", savedFinding.getLineRange());
        assertNotNull(savedFinding.getMetadata());

        // The persisted metadata is the full StructuredFinding JSON — it must
        // deserialize back to the finding that was recorded.
        StructuredFinding restored =
                objectMapper.readValue(savedFinding.getMetadata(), StructuredFinding.class);
        assertEquals(structured, restored);

        ArgumentCaptor<Evidence> evidenceCaptor = ArgumentCaptor.forClass(Evidence.class);
        verify(evidenceRepository, times(2)).save(evidenceCaptor.capture());
        assertEquals("UserController", evidenceCaptor.getAllValues().get(0).getClassName());
        assertEquals("10-50", evidenceCaptor.getAllValues().get(0).getLineRange());
        assertEquals("src/main/java/com/example/UserController.java",
                evidenceCaptor.getAllValues().get(1).getFilePath());
    }

    private StructuredFinding validStructuredFinding() {
        return StructuredFinding.builder()
                .repositoryId(1L)
                .filePath("src/main/java/com/example/UserController.java")
                .lineRange(10, 50)
                .targetClass("UserController")
                .targetMethod("deleteUser")
                .issueType("SECURITY")
                .severity("HIGH")
                .title("Missing @PreAuthorize on deleteUser")
                .description("The deleteUser endpoint lacks authorization")
                .evidenceSource("AST")
                .validationStatus("PENDING_VALIDATION")
                .evidenceReferences(List.of(
                        EvidenceItem.astNode("AST", "Class found", "CLASS", LineRange.of(10, 50),
                                Map.of("className", "UserController")),
                        EvidenceItem.ragChunk("RAG", "Semantic context", 0.9,
                                Map.of("filePath", "src/main/java/com/example/UserController.java"))))
                .build();
    }
}
