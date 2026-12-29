package com.example.Jark.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.example.Jark.agent.tools.AstTools;
import com.example.Jark.agent.tools.GraphTools;
import com.example.Jark.agent.tools.RagTools;
import com.example.Jark.agent.tools.RepositoryTools;
import com.example.Jark.repository.CodeRepositoryRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;

/**
 * Tests the real MCP server built by {@link McpServerConfig}: the registered
 * tool set, each tool's input schema, the servlet registration, and the
 * per-request authentication gate (an unauthenticated tool call must fail
 * with an error result, never reach a tool implementation).
 */
class McpServerConfigTest {

    private McpServerConfig config;
    private McpSyncServer server;

    @BeforeEach
    void setUp() {
        config = new McpServerConfig(
                mock(RepositoryTools.class),
                mock(AstTools.class),
                mock(GraphTools.class),
                mock(RagTools.class),
                mock(CodeRepositoryRepository.class),
                new ObjectMapper());
        server = config.jarkMcpServer(config.mcpTransportProvider());
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void mcpServer_exposesTwelveTools() {
        assertEquals(12, server.listTools().tools().size());
    }

    @Test
    void mcpTool_names_matchExpectedSet() {
        Set<String> names = new HashSet<>();
        server.listTools().tools().forEach(tool -> names.add(tool.name()));

        assertEquals(Set.of(
                "repository_read_file", "repository_list_files",
                "ast_find_class", "ast_find_method", "ast_find_annotation", "ast_find_method_annotation",
                "graph_find_dependencies", "graph_find_dependents", "graph_find_callers", "graph_find_callees",
                "rag_search_semantic_context", "rag_assemble_context"),
                names);
    }

    @Test
    void mcpTool_everyTool_requiresRepositoryId() {
        for (McpSchema.Tool tool : server.listTools().tools()) {
            McpSchema.JsonSchema schema = tool.inputSchema();
            assertTrue(schema.required().contains("repositoryId"),
                    tool.name() + " must require repositoryId");
            Map<String, Object> repositoryId = property(schema, "repositoryId");
            assertEquals("integer", repositoryId.get("type"));
            assertEquals(1, repositoryId.get("minimum"));
        }
    }

    @Test
    void mcpTool_inputSchemas_disallowAdditionalProperties() {
        for (McpSchema.Tool tool : server.listTools().tools()) {
            assertEquals(Boolean.FALSE, tool.inputSchema().additionalProperties(),
                    tool.name() + " must disallow additional properties");
        }
    }

    @Test
    void mcpTool_descriptions_areNonEmpty() {
        for (McpSchema.Tool tool : server.listTools().tools()) {
            assertNotNull(tool.description(), tool.name() + " must have a description");
            assertFalse(tool.description().isBlank(), tool.name() + " must have a description");
        }
    }

    @Test
    void mcpTool_repositoryReadFile_requiresFilePath() {
        McpSchema.Tool tool = toolByName("repository_read_file");
        assertEquals(List.of("repositoryId", "filePath"), tool.inputSchema().required());
        assertEquals("string", property(tool.inputSchema(), "filePath").get("type"));
    }

    @Test
    void mcpTool_repositoryListFiles_requiresOnlyRepositoryId() {
        McpSchema.Tool tool = toolByName("repository_list_files");
        assertEquals(List.of("repositoryId"), tool.inputSchema().required());
    }

    @Test
    void mcpTool_astFindClass_requiresClassName() {
        McpSchema.Tool tool = toolByName("ast_find_class");
        assertEquals(List.of("repositoryId", "className"), tool.inputSchema().required());
        assertEquals("string", property(tool.inputSchema(), "className").get("type"));
    }

    @Test
    void mcpTool_astFindMethodAnnotation_requiresAnnotationName() {
        McpSchema.Tool tool = toolByName("ast_find_method_annotation");
        assertEquals(List.of("repositoryId", "annotationName"), tool.inputSchema().required());
        assertEquals("string", property(tool.inputSchema(), "annotationName").get("type"));
    }

    @Test
    void mcpTool_graphFindCallers_requiresMethodId() {
        McpSchema.Tool tool = toolByName("graph_find_callers");
        assertEquals(List.of("repositoryId", "methodId"), tool.inputSchema().required());
        assertEquals("string", property(tool.inputSchema(), "methodId").get("type"));
    }

    @Test
    void mcpTool_ragSearchSemanticContext_schema() {
        McpSchema.Tool tool = toolByName("rag_search_semantic_context");
        assertEquals(List.of("repositoryId", "query"), tool.inputSchema().required());

        assertEquals("integer", property(tool.inputSchema(), "topK").get("type"));
        assertEquals(5, property(tool.inputSchema(), "topK").get("default"));
        assertEquals("array", property(tool.inputSchema(), "documentTypes").get("type"));
        assertEquals("string", ((Map<?, ?>) property(tool.inputSchema(), "documentTypes").get("items")).get("type"));
        assertEquals("string", property(tool.inputSchema(), "query").get("type"));
    }

    @Test
    void mcpTool_ragAssembleContext_schema() {
        McpSchema.Tool tool = toolByName("rag_assemble_context");
        assertEquals(List.of("repositoryId", "query"), tool.inputSchema().required());
        assertEquals(10, property(tool.inputSchema(), "topK").get("default"));
        assertEquals(2000, property(tool.inputSchema(), "maxTokens").get("default"));
    }

    @Test
    void mcpTransportProvider_servletRegisteredOnMcpPath() {
        HttpServletStreamableServerTransportProvider provider = config.mcpTransportProvider();
        var registration = config.mcpServlet(provider);

        assertTrue(registration.getUrlMappings().contains("/mcp/*"));
    }

    @Test
    void mcpTool_callWithoutAuthentication_returnsError() {
        McpSchema.CallToolResult result = server.callTool(McpSchema.CallToolRequest.builder()
                .name("repository_read_file")
                .arguments(Map.of("repositoryId", 1, "filePath", "pom.xml"))
                .build());

        assertEquals(Boolean.TRUE, result.isError());
        assertFalse(result.content().isEmpty());
        assertTrue(((McpSchema.TextContent) result.content().get(0)).text().contains("denied"));
    }

    private McpSchema.Tool toolByName(String name) {
        return server.listTools().tools().stream()
                .filter(tool -> tool.name().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError("MCP tool not registered: " + name));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> property(McpSchema.JsonSchema schema, String name) {
        Object value = schema.properties().get(name);
        assertNotNull(value, "Tool schema must define property: " + name);
        return (Map<String, Object>) value;
    }
}
