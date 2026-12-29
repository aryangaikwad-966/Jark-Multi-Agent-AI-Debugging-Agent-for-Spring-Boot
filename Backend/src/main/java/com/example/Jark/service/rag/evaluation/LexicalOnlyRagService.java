package com.example.Jark.service.rag.evaluation;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import com.example.Jark.dto.rag.AssembledContext;
import com.example.Jark.dto.rag.CodeChunk;
import com.example.Jark.dto.rag.RagQuery;
import com.example.Jark.dto.rag.ScoredChunk;
import com.example.Jark.service.rag.ContextAssemblerService;
import com.example.Jark.service.rag.RagService;
import com.example.Jark.service.rag.retrieval.LexicalRetriever;

/**
 * Lexical-only (BM25) baseline for the retrieval ablation.
 *
 * <p>Indexes through the full {@link RagService} so both configurations see
 * exactly the same chunks, but retrieves with the BM25 lexical channel only —
 * no vector, symbol or dependency channel and no RRF fusion. Comparing this
 * against the full 4-channel hybrid in {@link AblationStudyService} measures
 * what the vector/symbol/dependency channels and fusion actually add.
 *
 * <p>Deliberately not a Spring bean: the application has one {@link RagService}
 * bean (the full hybrid), and a second bean would make every
 * {@code RagService} injection ambiguous. The comparison service constructs
 * this wrapper programmatically for a benchmark run.
 */
public class LexicalOnlyRagService implements RagService {

    private final RagService fullRag;
    private final LexicalRetriever lexicalRetriever;
    private final ContextAssemblerService contextAssemblerService;

    public LexicalOnlyRagService(
            RagService fullRag,
            LexicalRetriever lexicalRetriever,
            ContextAssemblerService contextAssemblerService) {
        this.fullRag = fullRag;
        this.lexicalRetriever = lexicalRetriever;
        this.contextAssemblerService = contextAssemblerService;
    }

    @Override
    public List<CodeChunk> indexRepository(Long repositoryId, Path workspacePath) {
        return fullRag.indexRepository(repositoryId, workspacePath);
    }

    /**
     * BM25 lexical retrieval only. A query without a repository id has no
     * indexed chunks to search, so it retrieves nothing instead of failing.
     */
    @Override
    public List<ScoredChunk> retrieve(RagQuery query) {
        if (query == null || query.getRepositoryId() == null) {
            return Collections.emptyList();
        }
        List<CodeChunk> chunks = fullRag.getIndexedChunks(query.getRepositoryId());
        return lexicalRetriever.retrieve(chunks, query);
    }

    @Override
    public AssembledContext assembleContext(RagQuery query, int maxTokens) {
        return contextAssemblerService.assemble(retrieve(query), maxTokens);
    }

    @Override
    public List<CodeChunk> getIndexedChunks(Long repositoryId) {
        return fullRag.getIndexedChunks(repositoryId);
    }
}
