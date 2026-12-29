package com.example.Jark.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.Jark.agent.tools.RepositoryTools;
import com.example.Jark.dto.ApiResponse;
import com.example.Jark.security.AuthenticatedUser;
import com.example.Jark.service.RepositoryAccessService;

import lombok.RequiredArgsConstructor;

/**
 * Read-only source-code browser for an owned repository's checked-out
 * workspace. This is the same read path the investigation agent uses
 * ({@link RepositoryTools}): workspace-bounded, symlink-checked, and with
 * sensitive file names refused. File content is passed through the same
 * secret redaction the agent sees, so secrets are never rendered in the UI.
 *
 * <p>No endpoint here lists branches or organisations: the backend has no
 * branch-listing operation and no organisation model, so the UI keeps the
 * branch as a free-text value at registration time and repositories belong
 * to the signed-in account.
 */
@RestController
@RequestMapping("/api/v1/repositories/{id}/files")
@RequiredArgsConstructor
public class RepositoryFileController {

    private final RepositoryTools repositoryTools;
    private final RepositoryAccessService repositoryAccessService;

    /** List files and subdirectories of {@code path} (empty = workspace root). */
    @GetMapping
    public ResponseEntity<ApiResponse<RepositoryTools.ListFilesResponse>> listFiles(
            @PathVariable Long id,
            @RequestParam(defaultValue = "") String path,
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser) {
        repositoryAccessService.requireOwnedRepository(id, authenticatedUser);
        RepositoryTools.ListFilesResponse response =
                repositoryTools.listFiles().apply(new RepositoryTools.ListFilesRequest(id, path));
        if (!response.success()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResponse.error(response.message()));
        }
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    /** Read one file's (redacted) content from the workspace. */
    @GetMapping("/content")
    public ResponseEntity<ApiResponse<RepositoryTools.ReadFileResponse>> readFile(
            @PathVariable Long id,
            @RequestParam String path,
            @AuthenticationPrincipal AuthenticatedUser authenticatedUser) {
        repositoryAccessService.requireOwnedRepository(id, authenticatedUser);
        RepositoryTools.ReadFileResponse response =
                repositoryTools.readFile().apply(new RepositoryTools.ReadFileRequest(id, path));
        if (!response.success()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResponse.error(response.message()));
        }
        return ResponseEntity.ok(ApiResponse.success(response));
    }
}
