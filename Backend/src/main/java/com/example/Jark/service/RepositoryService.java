package com.example.Jark.service;

import com.example.Jark.dto.RegisterRepositoryRequest;
import com.example.Jark.dto.RepositoryResponse;
import com.example.Jark.dto.RepositoryStatusResponse;
import com.example.Jark.entity.CodeRepository;
import com.example.Jark.entity.User;
import com.example.Jark.exception.ResourceNotFoundException;
import com.example.Jark.repository.CodeRepositoryRepository;
import com.example.Jark.repository.UserRepository;
import com.example.Jark.service.rag.RagService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RepositoryService {

    private final CodeRepositoryRepository repositoryRepository;
    private final UserRepository userRepository;
    private final WorkspaceManager workspaceManager;
    private final GitService gitService;
    private final RepositoryValidator repositoryValidator;
    private final RagService ragService;

    /**
     * Registers a new repository and starts the ingestion process.
     * Note: In a real system, the cloning would be fully async/event-driven.
     * For now, we perform it synchronously or in a simple async block.
     */
    @Transactional
    public RepositoryResponse registerRepository(RegisterRepositoryRequest request, Long authenticatedUserId) {
        String repositoryUrl = RepositoryUrlValidator.validateRepositoryUrl(request.getUrl()).toASCIIString();
        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User", authenticatedUserId));

        if (repositoryRepository.existsByUserIdAndUrl(user.getId(), repositoryUrl)) {
            throw new IllegalArgumentException("Repository already registered for this user");
        }

        CodeRepository repository = new CodeRepository();
        repository.setUser(user);
        repository.setUrl(repositoryUrl);
        repository.setBranch(request.getBranch());
        
        // Extract a simple name from URL
        String name = extractNameFromUrl(repositoryUrl);
        repository.setName(name);
        repository.setStatus("CLONING");

        CodeRepository saved = repositoryRepository.save(repository);
        
        // Start ingestion process (synchronous for MVP, can be moved to @Async)
        ingestRepository(saved.getId());

        // Re-fetch to get updated status
        return RepositoryResponse.fromEntity(repositoryRepository.findById(saved.getId()).orElse(saved));
    }

    /**
     * Performs the actual clone, validation, and indexing.
     * Indexing runs synchronously in the ingest flow (ingestion itself is
     * synchronous for MVP): a repository is only READY once its code is
     * indexed, so retrieval never silently returns empty results for a
     * READY repository. If indexing fails, the clone is still valid, so the
     * workspace is kept for a later re-index and the repository is marked
     * INDEX_FAILED instead of READY.
     */
    public void ingestRepository(Long repositoryId) {
        CodeRepository repository = repositoryRepository.findById(repositoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Repository", repositoryId));

        try {
            // Allocate isolated workspace
            Path workspacePath = workspaceManager.allocateWorkspace(repositoryId);

            // Clone repository
            gitService.cloneRepository(repository.getUrl(), repository.getBranch(), workspacePath);

            // Validate repository
            RepositoryStatusResponse validationResponse = new RepositoryStatusResponse();
            boolean isValid = repositoryValidator.validateJavaSpringProject(workspacePath, validationResponse);

            if (isValid) {
                repository.setLocalPath(workspacePath.toString());
                try {
                    ragService.indexRepository(repository.getId(), workspacePath);
                    repository.setStatus("READY");
                } catch (Exception e) {
                    // Clone and validation succeeded, so keep the workspace:
                    // indexing can be retried without re-cloning.
                    log.error("Repository {} cloned and validated but indexing failed: {}",
                            repositoryId, e.getMessage(), e);
                    repository.setStatus("INDEX_FAILED");
                }
            } else {
                repository.setStatus("FAILED");
                workspaceManager.cleanupWorkspace(workspacePath);
            }

            repositoryRepository.save(repository);

        } catch (Exception e) {
            log.error("Failed to ingest repository {} ({})", repositoryId, e.getClass().getSimpleName());
            repository.setStatus("FAILED");
            repositoryRepository.save(repository);
        }
    }

    @Transactional(readOnly = true)
    public RepositoryResponse getRepository(Long id) {
        CodeRepository repo = repositoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Repository", id));
        return RepositoryResponse.fromEntity(repo);
    }

    /** Returns a repository only when it belongs to the authenticated user. */
    @Transactional(readOnly = true)
    public RepositoryResponse getRepository(Long id, Long userId) {
        return RepositoryResponse.fromEntity(findOwnedRepository(id, userId));
    }

    @Transactional(readOnly = true)
    public List<RepositoryResponse> listUserRepositories(Long userId) {
        return repositoryRepository.findByUserId(userId).stream()
                .map(RepositoryResponse::fromEntity)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public RepositoryStatusResponse getRepositoryStatus(Long id) {
        CodeRepository repo = repositoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Repository", id));
        
        RepositoryStatusResponse status = new RepositoryStatusResponse();
        status.setId(repo.getId());
        status.setName(repo.getName());
        status.setStatus(repo.getStatus());
        status.setLastUpdatedAt(repo.getUpdatedAt());
        
        return status;
    }

    @Transactional(readOnly = true)
    public RepositoryStatusResponse getRepositoryStatus(Long id, Long userId) {
        CodeRepository repo = findOwnedRepository(id, userId);
        RepositoryStatusResponse status = new RepositoryStatusResponse();
        status.setId(repo.getId());
        status.setName(repo.getName());
        status.setStatus(repo.getStatus());
        status.setLastUpdatedAt(repo.getUpdatedAt());
        return status;
    }

    @Transactional
    public void deleteRepository(Long id) {
        CodeRepository repo = repositoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Repository", id));
        
        if (repo.getLocalPath() != null) {
            workspaceManager.cleanupWorkspace(Path.of(repo.getLocalPath()));
        }
        
        repositoryRepository.delete(repo);
    }

    @Transactional
    public void deleteRepository(Long id, Long userId) {
        CodeRepository repo = findOwnedRepository(id, userId);
        if (repo.getLocalPath() != null) {
            workspaceManager.cleanupWorkspace(Path.of(repo.getLocalPath()));
        }
        repositoryRepository.delete(repo);
    }

    private CodeRepository findOwnedRepository(Long id, Long userId) {
        CodeRepository repository = repositoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Repository", id));
        if (repository.getUser() == null || !userId.equals(repository.getUser().getId())) {
            // Do not disclose the existence of another user's repository.
            throw new ResourceNotFoundException("Repository", id);
        }
        return repository;
    }

    private String extractNameFromUrl(String url) {
        String name = url;
        if (name.endsWith(".git")) {
            name = name.substring(0, name.length() - 4);
        }
        int lastSlash = name.lastIndexOf('/');
        if (lastSlash >= 0) {
            name = name.substring(lastSlash + 1);
        }
        return name;
    }
}
