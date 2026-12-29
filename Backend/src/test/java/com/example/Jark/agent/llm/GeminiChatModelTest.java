package com.example.Jark.agent.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Verifies the Gemini adapter against a stubbed transport — no network, no
 * key, no live Gemini. Covers request mapping, response parsing, and the
 * failure paths that {@link ModelExecutionService} turns into recorded
 * failed executions.
 */
class GeminiChatModelTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String SUCCESS_JSON = """
            {"candidates":[{"content":{"parts":[{"text":"hello from gemini"}],
            "role":"model"},"finishReason":"STOP"}],
            "usageMetadata":{"promptTokenCount":10,"candidatesTokenCount":4}}""";

    private GeminiChatModel modelWith(GeminiTransport transport) {
        return new GeminiChatModel("test-key", "gemini-2.5-flash",
                GeminiChatModel.DEFAULT_BASE_URL, transport, new ObjectMapper());
    }

    @Test
    void constructorRejectsBlankKey() {
        assertThrows(IllegalArgumentException.class,
                () -> new GeminiChatModel("  ", "gemini-2.5-flash"));
    }

    @Test
    void constructorRejectsInvalidModelName() {
        assertThrows(IllegalArgumentException.class,
                () -> new GeminiChatModel("test-key", "gemini 2.5 flash"));
        assertThrows(IllegalArgumentException.class,
                () -> new GeminiChatModel("test-key", "../escape"));
    }

    @Test
    void buildRequestMapsSystemUserAndAssistantRoles() throws Exception {
        GeminiChatModel model = modelWith((url, body) -> SUCCESS_JSON);
        Prompt prompt = new Prompt(List.of(
                new SystemMessage("be terse"),
                new UserMessage("why does deleteUser fail?"),
                new AssistantMessage("checking"),
                new UserMessage("and then?")));

        JsonNode root = MAPPER.readTree(model.buildRequest(prompt));

        assertEquals("be terse", root.path("system_instruction").path("parts").get(0)
                .path("text").asText());
        assertEquals(3, root.path("contents").size());
        assertEquals("user", root.path("contents").get(0).path("role").asText());
        assertEquals("why does deleteUser fail?",
                root.path("contents").get(0).path("parts").get(0).path("text").asText());
        assertEquals("model", root.path("contents").get(1).path("role").asText());
        assertEquals("and then?",
                root.path("contents").get(2).path("parts").get(0).path("text").asText());
        assertEquals(0.2, root.path("generationConfig").path("temperature").asDouble());
    }

    @Test
    void buildRequestMergesConsecutiveSameRoleMessages() throws Exception {
        GeminiChatModel model = modelWith((url, body) -> SUCCESS_JSON);
        Prompt prompt = new Prompt(List.of(
                new UserMessage("first part"),
                new UserMessage("second part")));

        JsonNode root = MAPPER.readTree(model.buildRequest(prompt));

        assertEquals(1, root.path("contents").size());
        assertTrue(root.path("contents").get(0).path("parts").get(0).path("text").asText()
                .contains("first part"));
        assertTrue(root.path("contents").get(0).path("parts").get(0).path("text").asText()
                .contains("second part"));
    }

    @Test
    void buildRequestRejectsEmptyPrompt() {
        GeminiChatModel model = modelWith((url, body) -> SUCCESS_JSON);
        assertThrows(IllegalStateException.class,
                () -> model.buildRequest(new Prompt(List.of())));
    }

    @Test
    void callReturnsCandidateText() {
        GeminiChatModel model = modelWith((url, body) -> SUCCESS_JSON);
        String content = model.call(new Prompt(new UserMessage("hi"))).getResult().getOutput().getContent();
        assertEquals("hello from gemini", content);
    }

    @Test
    void callPostsToGenerateContentEndpoint() {
        String[] seenUrl = new String[1];
        GeminiChatModel model = modelWith((url, body) -> {
            seenUrl[0] = url;
            return SUCCESS_JSON;
        });
        model.call(new Prompt(new UserMessage("hi")));
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
                seenUrl[0]);
    }

    @Test
    void callFailsWhenResponseHasNoCandidates() {
        GeminiChatModel model = modelWith((url, body) -> "{\"candidates\":[]}");
        assertThrows(IllegalStateException.class,
                () -> model.call(new Prompt(new UserMessage("hi"))));
    }

    @Test
    void callFailsWhenResponseIsNotJson() {
        GeminiChatModel model = modelWith((url, body) -> "not json at all");
        assertThrows(IllegalStateException.class,
                () -> model.call(new Prompt(new UserMessage("hi"))));
    }

    @Test
    void callWrapsTransportFailures() {
        GeminiChatModel model = modelWith((url, body) -> {
            throw new IOException("connection refused");
        });
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> model.call(new Prompt(new UserMessage("hi"))));
        assertTrue(error.getMessage().contains("connection refused"));
    }

    @Test
    void extractTextConcatenatesAllParts() {
        GeminiChatModel model = modelWith((url, body) -> SUCCESS_JSON);
        String text = model.extractText(
                "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"a\"},{\"text\":\"b\"}]}}]}");
        assertEquals("ab", text);
    }

    @Test
    void defaultOptionsAreNullLikeTheExistingStubModels() {
        GeminiChatModel model = modelWith((url, body) -> SUCCESS_JSON);
        assertNull(model.getDefaultOptions());
        assertFalse(model.buildRequest(new Prompt(new UserMessage("x"))).isBlank());
    }
}
