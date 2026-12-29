package com.example.Jark.agent.llm;

import java.util.function.Function;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.example.Jark.agent.llm.LlmProperties.ModelSpec;

/**
 * ChatClient factory for Gemini models via the Gemini Developer API
 * (Google AI Studio, API-key auth), backed by {@link GeminiChatModel}.
 *
 * <p>Key rule: the API key comes only from the environment — the env var named
 * by {@link ModelSpec#getApiKeyEnv()}, defaulting to {@code GOOGLE_API_KEY}.
 * No key is ever hardcoded, read from a file, or logged. When no key is set,
 * {@link #supports(ModelSpec)} returns {@code false}, so
 * {@link ModelRegistry#clientFor(ModelSpec)} yields empty and
 * {@link ModelExecutionService} records a clean failed execution instead of
 * throwing — the app boots and the stage degrades gracefully to the Ollama
 * models. A live Gemini run needs a real key; none is configured here.
 */
@Component
public class GeminiChatClientFactory implements ChatClientFactory {

    /** Default environment variable holding the Gemini Developer API key. */
    public static final String DEFAULT_API_KEY_ENV = "GOOGLE_API_KEY";

    private final Function<String, String> envReader;

    @Autowired
    public GeminiChatClientFactory() {
        this(System::getenv);
    }

    GeminiChatClientFactory(Function<String, String> envReader) {
        this.envReader = envReader;
    }

    @Override
    public boolean supports(ModelSpec spec) {
        return "gemini".equalsIgnoreCase(spec.getProvider()) && resolveApiKey(spec) != null;
    }

    @Override
    public ChatClient create(ModelSpec spec) {
        String apiKey = resolveApiKey(spec);
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Gemini API key not configured: set environment variable "
                    + apiKeyEnvName(spec) + " (never commit a key; see application.yml)");
        }
        String baseUrl = spec.getBaseUrl() == null || spec.getBaseUrl().isBlank()
                ? GeminiChatModel.DEFAULT_BASE_URL : spec.getBaseUrl();
        return ChatClient.builder(new GeminiChatModel(apiKey, spec.getModel(), baseUrl)).build();
    }

    String resolveApiKey(ModelSpec spec) {
        String value = envReader.apply(apiKeyEnvName(spec));
        return value == null || value.isBlank() ? null : value;
    }

    private String apiKeyEnvName(ModelSpec spec) {
        return spec.getApiKeyEnv() == null || spec.getApiKeyEnv().isBlank()
                ? DEFAULT_API_KEY_ENV : spec.getApiKeyEnv();
    }
}
