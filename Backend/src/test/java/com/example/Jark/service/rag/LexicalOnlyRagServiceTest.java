package com.example.Jark.service.rag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.Jark.dto.rag.AssembledContext;
import com.example.Jark.dto.rag.CodeChunk;
import com.example.Jark.dto.rag.DocumentType;
import com.example.Jark.dto.rag.RagQuery;
import com.example.Jark.dto.rag.ScoredChunk;
import com.example.Jark.service.rag.evaluation.LexicalOnlyRagService;
import com.example.Jark.service.rag.retrieval.LexicalRetriever;

/**
 * Tests the BM25-only baseline used by the retrieval ablation: it retrieves
 * through the lexical channel alone, delegates indexing to the full service,
 * and retrieves nothing for a query without a repository id. Pure unit test —
 * real {@link LexicalRetriever} and {@link ContextAssemblerService}, stubbed
 * full {@link RagService} — no Spring, no database, no vector store.
 */
class LexicalOnlyRagServiceTest {

    private final CodeChunk paymentChunk = CodeChunk.builder().id("payment-chunk")
            .className("com.example.fixture.controller.PaymentController")
            .documentType(DocumentType.SOURCE_CODE)
            .content("PaymentController charge idempotency payment duplicate charge")
            .build();
    private final CodeChunk orderChunk = CodeChunk.builder().id("order-chunk")
            .className("com.example.fixture.service.OrderService")
            .documentType(DocumentType.SOURCE_CODE)
            .content("OrderService createOrder transaction order items repository")
            .build();

    private final RagService fullRag = new StubFullRagService(List.of(paymentChunk, orderChunk));
    private final LexicalOnlyRagService baseline = new LexicalOnlyRagService(
            fullRag, new LexicalRetriever(), new ContextAssemblerService());

    @Test
    void retrieve_returnsLexicalMatchesOnly() {
        RagQuery query = RagQuery.builder().repositoryId(1L).query("payment charge").topK(5).build();

        List<ScoredChunk> results = baseline.retrieve(query);

        // Only the payment chunk shares terms with the query; the order chunk
        // scores nothing on BM25 and is absent, not merely ranked lower.
        assertEquals(1, results.size());
        assertEquals("payment-chunk", results.get(0).getChunk().getId());
        assertEquals("LEXICAL", results.get(0).getPrimarySource());
    }

    @Test
    void retrieve_withoutRepositoryId_returnsNothing() {
        RagQuery query = RagQuery.builder().query("payment").topK(5).build();

        assertTrue(baseline.retrieve(query).isEmpty());
    }

    @Test
    void retrieve_nullQuery_returnsNothing() {
        assertTrue(baseline.retrieve(null).isEmpty());
    }

    @Test
    void assembleContext_assemblesLexicalResultsWithinBudget() {
        RagQuery query = RagQuery.builder().repositoryId(1L).query("payment charge").topK(5).build();

        AssembledContext context = baseline.assembleContext(query, 1000);

        assertNotNull(context);
        assertFalse(context.getChunks().isEmpty());
        assertEquals("payment-chunk", context.getChunks().get(0).getChunk().getId());
    }

    @Test
    void indexAndChunks_delegateToFullRag() {
        assertEquals(List.of(paymentChunk, orderChunk),
                baseline.indexRepository(1L, Path.of("/workspace")));
        assertEquals(List.of(paymentChunk, orderChunk), baseline.getIndexedChunks(1L));
    }

    private static final class StubFullRagService implements RagService {
        private final List<CodeChunk> chunks;

        private StubFullRagService(List<CodeChunk> chunks) {
            this.chunks = chunks;
        }

        @Override
        public List<CodeChunk> indexRepository(Long repositoryId, Path workspacePath) {
            return chunks;
        }

        @Override
        public List<ScoredChunk> retrieve(RagQuery query) {
            throw new UnsupportedOperationException("baseline test must not call full retrieval");
        }

        @Override
        public AssembledContext assembleContext(RagQuery query, int maxTokens) {
            throw new UnsupportedOperationException("baseline test must not call full assembly");
        }

        @Override
        public List<CodeChunk> getIndexedChunks(Long repositoryId) {
            return chunks;
        }
    }
}
