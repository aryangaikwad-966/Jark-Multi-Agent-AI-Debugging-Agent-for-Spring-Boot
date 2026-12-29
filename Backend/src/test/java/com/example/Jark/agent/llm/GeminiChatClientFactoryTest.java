package com.example.Jark.agent.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.Jark.agent.llm.LlmProperties.ModelSpec;

/**
 * Verifies the Gemini factory's key discipline: a Gemini model is supported
 * only when its API key is present in the environment, never otherwise — so
 * the app boots with no key configured and the stage degrades to Ollama.
 * No real key is used here; the environment is stubbed with a test map.
 */
class GeminiChatClientFactoryTest {

    private ModelSpec spec(String provider, String apiKeyEnv) {
        ModelSpec spec = new ModelSpec();
        spec.setId("gemini-test");
        spec.setProvider(provider);
        spec.setModel("gemini-2.5-flash");
        spec.setApiKeyEnv(apiKeyEnv);
        return spec;
    }

    @Test
    void supportsGeminiWhenDefaultKeyPresent() {
        GeminiChatClientFactory factory =
                new GeminiChatClientFactory(Map.of("GOOGLE_API_KEY", "test-key")::get);
        assertTrue(factory.supports(spec("gemini", null)));
    }

    @Test
    void supportsGeminiWhenCustomKeyEnvPresent() {
        GeminiChatClientFactory factory =
                new GeminiChatClientFactory(Map.of("MY_GEMINI_KEY", "test-key")::get);
        assertTrue(factory.supports(spec("gemini", "MY_GEMINI_KEY")));
    }

    @Test
    void doesNotSupportGeminiWhenKeyAbsent() {
        GeminiChatClientFactory factory = new GeminiChatClientFactory(Map.of()::get);
        assertFalse(factory.supports(spec("gemini", null)));
        assertFalse(factory.supports(spec("gemini", "GOOGLE_API_KEY")));
    }

    @Test
    void doesNotSupportOtherProviders() {
        GeminiChatClientFactory factory =
                new GeminiChatClientFactory(Map.of("GOOGLE_API_KEY", "test-key")::get);
        assertFalse(factory.supports(spec("ollama", null)));
        assertFalse(factory.supports(spec("openai", null)));
    }

    @Test
    void createBuildsClientWhenKeyPresent() {
        GeminiChatClientFactory factory =
                new GeminiChatClientFactory(Map.of("GOOGLE_API_KEY", "test-key")::get);
        assertNotNull(factory.create(spec("gemini", null)));
    }

    @Test
    void createFailsFastWhenKeyAbsent() {
        GeminiChatClientFactory factory = new GeminiChatClientFactory(Map.of()::get);
        IllegalStateException error = assertThrows(
                IllegalStateException.class, () -> factory.create(spec("gemini", null)));
        assertTrue(error.getMessage().contains("GOOGLE_API_KEY"));
    }

    @Test
    void resolveApiKeyReadsNamedEnvVar() {
        GeminiChatClientFactory factory =
                new GeminiChatClientFactory(Map.of("CUSTOM_KEY", "secret-value")::get);
        assertEquals("secret-value", factory.resolveApiKey(spec("gemini", "CUSTOM_KEY")));
    }
}
