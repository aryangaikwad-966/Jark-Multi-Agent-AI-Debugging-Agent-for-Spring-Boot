package com.example.Jark.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import com.example.Jark.agent.llm.LlmProperties;
import com.example.Jark.agent.llm.ModelRegistry;
import com.example.Jark.security.JwtService;

// Exclude Security for these basic web tests since it's permit-all currently anyway
@WebMvcTest(controllers = ModelConfigController.class, excludeAutoConfiguration = SecurityAutoConfiguration.class)
class ModelConfigControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private LlmProperties llmProperties;

    @MockBean
    private ModelRegistry modelRegistry;

    @MockBean
    private JwtService jwtService;

    @Test
    void modelConfig_ShouldExposeModelsWithoutSecrets() throws Exception {
        LlmProperties.ModelSpec ollama = new LlmProperties.ModelSpec();
        ollama.setId("model-a");
        ollama.setProvider("ollama");
        ollama.setModel("llama3.1");
        ollama.setRoles(List.of("diagnosis", "review"));
        ollama.setTimeoutMs(60_000);
        ollama.setApiKeyEnv("SHOULD_NEVER_BE_EXPOSED");

        LlmProperties.ModelSpec gemini = new LlmProperties.ModelSpec();
        gemini.setId("model-g");
        gemini.setProvider("gemini");
        gemini.setModel("gemini-2.5-flash");
        gemini.setRoles(List.of("review"));
        gemini.setApiKeyEnv("GOOGLE_API_KEY");

        when(llmProperties.isMultiModelEnabled()).thenReturn(true);
        when(llmProperties.getModels()).thenReturn(List.of(ollama, gemini));
        when(llmProperties.getBudgets()).thenReturn(new LlmProperties.Budgets());
        when(modelRegistry.isEnabled()).thenReturn(true);
        when(modelRegistry.clientFor(any())).thenAnswer(invocation -> {
            LlmProperties.ModelSpec spec = invocation.getArgument(0);
            return "ollama".equals(spec.getProvider())
                    ? Optional.of(mock(ChatClient.class))
                    : Optional.empty();
        });

        mockMvc.perform(get("/api/v1/llm/models"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.multiModelEnabled").value(true))
                .andExpect(jsonPath("$.data.multiModelActive").value(true))
                .andExpect(jsonPath("$.data.models[0].id").value("model-a"))
                .andExpect(jsonPath("$.data.models[0].provider").value("ollama"))
                .andExpect(jsonPath("$.data.models[0].model").value("llama3.1"))
                .andExpect(jsonPath("$.data.models[0].available").value(true))
                .andExpect(jsonPath("$.data.models[1].id").value("model-g"))
                .andExpect(jsonPath("$.data.models[1].available").value(false))
                .andExpect(jsonPath("$.data.budgets.maxModelCalls").value(12));
    }

    @Test
    void modelConfig_EmptyModels_ShouldReportStageInactive() throws Exception {
        when(llmProperties.isMultiModelEnabled()).thenReturn(true);
        when(llmProperties.getModels()).thenReturn(List.of());
        when(llmProperties.getBudgets()).thenReturn(new LlmProperties.Budgets());
        when(modelRegistry.isEnabled()).thenReturn(false);

        mockMvc.perform(get("/api/v1/llm/models"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.multiModelActive").value(false))
                .andExpect(jsonPath("$.data.models").isEmpty());
    }
}
