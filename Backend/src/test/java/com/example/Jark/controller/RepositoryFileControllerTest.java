package com.example.Jark.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import com.example.Jark.agent.tools.RepositoryTools;
import com.example.Jark.security.AuthenticatedUser;
import com.example.Jark.security.JwtService;
import com.example.Jark.service.RepositoryAccessService;

// Exclude Security for these basic web tests since it's permit-all currently anyway
@WebMvcTest(controllers = RepositoryFileController.class, excludeAutoConfiguration = SecurityAutoConfiguration.class)
class RepositoryFileControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private RepositoryTools repositoryTools;

    @MockBean
    private RepositoryAccessService repositoryAccessService;

    @MockBean
    private JwtService jwtService;

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void listFiles_OwnedRepository_ShouldReturnFilesAndDirectories() throws Exception {
        authenticateAs(1L);
        when(repositoryTools.listFiles()).thenReturn(request ->
                new RepositoryTools.ListFilesResponse(true, "Files listed successfully",
                        List.of(new RepositoryTools.FileInfo("src/Main.java", "Main.java", 120L, "2026-12-29T00:00:00Z")),
                        List.of("src/main"),
                        ""));
        when(repositoryAccessService.requireOwnedRepository(eq(1L), any())).thenReturn(null);

        mockMvc.perform(get("/api/v1/repositories/1/files"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.files[0].fileName").value("Main.java"))
                .andExpect(jsonPath("$.data.directories[0]").value("src/main"));
    }

    @Test
    void listFiles_ToolReportsFailure_ShouldReturnNotFound() throws Exception {
        authenticateAs(1L);
        when(repositoryTools.listFiles()).thenReturn(request ->
                new RepositoryTools.ListFilesResponse(false, "Directory not found or not accessible", null, null, null));
        when(repositoryAccessService.requireOwnedRepository(eq(1L), any())).thenReturn(null);

        mockMvc.perform(get("/api/v1/repositories/1/files").param("path", "nope"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void readFile_OwnedRepository_ShouldReturnContent() throws Exception {
        authenticateAs(1L);
        when(repositoryTools.readFile()).thenReturn(request ->
                new RepositoryTools.ReadFileResponse(true, "File read successfully", "class Main {}", "src/Main.java"));
        when(repositoryAccessService.requireOwnedRepository(eq(1L), any())).thenReturn(null);

        mockMvc.perform(get("/api/v1/repositories/1/files/content").param("path", "src/Main.java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content").value("class Main {}"));
    }

    @Test
    void readFile_ToolReportsFailure_ShouldReturnNotFound() throws Exception {
        authenticateAs(1L);
        when(repositoryTools.readFile()).thenReturn(request ->
                new RepositoryTools.ReadFileResponse(false, "File not found or not accessible", null, null));
        when(repositoryAccessService.requireOwnedRepository(eq(1L), any())).thenReturn(null);

        mockMvc.perform(get("/api/v1/repositories/1/files/content").param("path", "missing.java"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    private void authenticateAs(Long userId) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedUser(userId, "test-user"), null));
        SecurityContextHolder.setContext(context);
    }
}
