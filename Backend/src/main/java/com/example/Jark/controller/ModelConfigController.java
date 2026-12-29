package com.example.Jark.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.Jark.agent.llm.LlmProperties;
import com.example.Jark.agent.llm.ModelRegistry;
import com.example.Jark.dto.ApiResponse;

import lombok.RequiredArgsConstructor;

/**
 * Read-only view of the server-side multi-LLM configuration
 * ({@code jark.llm.*}). The UI shows this so operators can see which models
 * are configured, which roles they play, and whether a client can be built
 * for them right now — without ever exposing an API key. There is no write
 * endpoint: model membership is deployment configuration, so changing it
 * means editing {@code application.yml} (or the environment) and restarting.
 *
 * <p>{@code available} is true when a {@code ChatClientFactory} supports the
 * spec at request time — e.g. a Gemini model reports unavailable when its
 * {@code apiKeyEnv} variable is unset. It performs no model call.
 */
@RestController
@RequestMapping("/api/v1/llm")
@RequiredArgsConstructor
public class ModelConfigController {

    private final LlmProperties llmProperties;
    private final ModelRegistry modelRegistry;

    @GetMapping("/models")
    public ResponseEntity<ApiResponse<LlmConfigResponse>> modelConfig() {
        List<ModelView> models = llmProperties.getModels().stream()
                .map(spec -> new ModelView(
                        spec.getId(),
                        spec.getProvider(),
                        spec.getModel(),
                        spec.getRoles() == null ? List.of() : List.copyOf(spec.getRoles()),
                        spec.getTimeoutMs(),
                        modelRegistry.clientFor(spec).isPresent()))
                .toList();
        LlmProperties.Budgets budgets = llmProperties.getBudgets();
        return ResponseEntity.ok(ApiResponse.success(new LlmConfigResponse(
                llmProperties.isMultiModelEnabled(),
                modelRegistry.isEnabled(),
                models,
                new BudgetsView(
                        budgets.getMaxModelCalls(),
                        budgets.getMaxChallengeRounds(),
                        budgets.getMaxHypotheses(),
                        budgets.getMaxConcurrentModels()))));
    }

    public record LlmConfigResponse(
            boolean multiModelEnabled,
            boolean multiModelActive,
            List<ModelView> models,
            BudgetsView budgets) {}

    public record ModelView(
            String id,
            String provider,
            String model,
            List<String> roles,
            long timeoutMs,
            boolean available) {}

    public record BudgetsView(
            int maxModelCalls,
            int maxChallengeRounds,
            int maxHypotheses,
            int maxConcurrentModels) {}
}
