package com.example.Jark.agent.llm;

import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Minimal {@link ChatModel} for the Gemini Developer API (Google AI Studio,
 * API-key auth) over plain HTTPS — the thinnest correct Gemini provider for
 * Spring AI {@code 1.0.0-M1}.
 *
 * <p>Why an adapter instead of a starter: no Gemini starter exists for
 * 1.0.0-M1. The Google GenAI starter ({@code spring-ai-starter-model-google-genai})
 * arrived with Spring AI 1.1.0-M1, and the Vertex AI Gemini starter needs a GCP
 * project plus Application Default Credentials — not a plain API key. Upgrading
 * Spring AI to reach the GenAI starter is out of scope for this step, so this
 * adapter implements the already-declared {@link ChatModel} interface against
 * the public {@code generateContent} REST endpoint, using only the JDK HTTP
 * client and Jackson (both already on the classpath). No new dependency.
 *
 * <p>The API key is never stored here beyond the call — it arrives from the
 * environment via {@link GeminiChatClientFactory} and is sent only in the
 * {@code x-goog-api-key} header to Google's API. Without a key the factory
 * reports the provider unsupported and the app still boots.
 */
public class GeminiChatModel implements ChatModel {

    /** Gemini Developer API base URL. Overridable per model spec via base-url. */
    public static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com";

    private static final String GENERATE_CONTENT_PATH = "/v1beta/models/%s:generateContent";
    private static final Pattern MODEL_NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");
    private static final float TEMPERATURE = 0.2f;

    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final GeminiTransport transport;
    private final ObjectMapper objectMapper;

    /** Production constructor: default base URL, JDK transport, default mapper. */
    public GeminiChatModel(String apiKey, String model) {
        this(apiKey, model, DEFAULT_BASE_URL, null, new ObjectMapper());
    }

    /** Production constructor with an explicit base URL (per model spec). */
    public GeminiChatModel(String apiKey, String model, String baseUrl) {
        this(apiKey, model, baseUrl, null, new ObjectMapper());
    }

    GeminiChatModel(String apiKey, String model, String baseUrl,
                    GeminiTransport transport, ObjectMapper objectMapper) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException("Gemini API key must not be blank");
        }
        if (model == null || !MODEL_NAME.matcher(model).matches()) {
            throw new IllegalArgumentException("Invalid Gemini model name: " + model);
        }
        this.apiKey = apiKey;
        this.model = model;
        this.baseUrl = baseUrl == null || baseUrl.isBlank()
                ? DEFAULT_BASE_URL : stripTrailingSlash(baseUrl);
        this.transport = transport == null
                ? new JdkHttpGeminiTransport(apiKey) : transport;
        this.objectMapper = objectMapper;
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        String requestJson = buildRequest(prompt);
        String responseJson;
        try {
            responseJson = transport.post(generateContentUrl(), requestJson);
        } catch (IOException e) {
            throw new IllegalStateException("Gemini call failed: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Gemini call interrupted", e);
        }
        return new ChatResponse(List.of(new Generation(extractText(responseJson))));
    }

    @Override
    public ChatOptions getDefaultOptions() {
        return null;
    }

    private String generateContentUrl() {
        return baseUrl + GENERATE_CONTENT_PATH.formatted(model);
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    /**
     * Builds the {@code generateContent} request body: system messages become
     * {@code system_instruction}, user messages become {@code user} contents and
     * assistant messages become {@code model} contents. Consecutive messages
     * with the same role are merged, because the API requires alternating roles.
     */
    String buildRequest(Prompt prompt) {
        List<Message> messages = prompt == null ? List.of() : prompt.getInstructions();
        ArrayNode contents = objectMapper.createArrayNode();
        String systemText = null;
        for (Message message : messages) {
            String text = message.getContent();
            if (text == null || text.isBlank()) {
                continue;
            }
            if (message.getMessageType() == MessageType.SYSTEM) {
                systemText = systemText == null ? text : systemText + "\n" + text;
            } else if (message.getMessageType() == MessageType.ASSISTANT) {
                addContent(contents, "model", text);
            } else {
                addContent(contents, "user", text);
            }
        }
        if (contents.isEmpty()) {
            throw new IllegalStateException("Gemini prompt has no content");
        }
        ObjectNode root = objectMapper.createObjectNode();
        if (systemText != null) {
            ObjectNode systemInstruction = objectMapper.createObjectNode();
            ArrayNode parts = objectMapper.createArrayNode();
            ObjectNode part = objectMapper.createObjectNode();
            part.put("text", systemText);
            parts.add(part);
            systemInstruction.set("parts", parts);
            root.set("system_instruction", systemInstruction);
        }
        root.set("contents", contents);
        ObjectNode generationConfig = objectMapper.createObjectNode();
        generationConfig.put("temperature", TEMPERATURE);
        root.set("generationConfig", generationConfig);
        try {
            return objectMapper.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to build Gemini request", e);
        }
    }

    private void addContent(ArrayNode contents, String role, String text) {
        if (!contents.isEmpty()) {
            ObjectNode last = (ObjectNode) contents.get(contents.size() - 1);
            if (role.equals(last.get("role").asText())) {
                ArrayNode parts = (ArrayNode) last.get("parts");
                ObjectNode lastPart = (ObjectNode) parts.get(parts.size() - 1);
                lastPart.put("text", lastPart.get("text").asText() + "\n" + text);
                return;
            }
        }
        ObjectNode content = objectMapper.createObjectNode();
        content.put("role", role);
        ArrayNode parts = objectMapper.createArrayNode();
        ObjectNode part = objectMapper.createObjectNode();
        part.put("text", text);
        parts.add(part);
        content.set("parts", parts);
        contents.add(content);
    }

    /**
     * Extracts the concatenated text of the candidates' parts. A
     * response with no usable text is a failure, not an empty diagnosis.
     */
    String extractText(String responseJson) {
        JsonNode root = readTree(responseJson);
        StringBuilder text = new StringBuilder();
        JsonNode candidates = root.path("candidates");
        if (candidates.isArray()) {
            for (JsonNode candidate : candidates) {
                for (JsonNode part : candidate.path("content").path("parts")) {
                    JsonNode partText = part.path("text");
                    if (partText.isTextual()) {
                        text.append(partText.asText());
                    }
                }
            }
        }
        if (text.isEmpty()) {
            throw new IllegalStateException("Gemini returned no text candidates: "
                    + truncate(responseJson, 500));
        }
        return text.toString();
    }

    private JsonNode readTree(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to parse Gemini response", e);
        }
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.substring(0, Math.min(value.length(), maxLength));
    }
}
