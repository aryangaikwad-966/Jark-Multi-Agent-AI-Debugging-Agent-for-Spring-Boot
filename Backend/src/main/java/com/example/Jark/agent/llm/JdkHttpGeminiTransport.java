package com.example.Jark.agent.llm;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * JDK-only {@link GeminiTransport}: posts to the Gemini Developer API
 * (generativelanguage.googleapis.com) with the API key in the
 * {@code x-goog-api-key} header. No extra dependency — the JDK HTTP client
 * is all this needs. Any failure surfaces as an exception, which
 * {@link ModelExecutionService} records as a failed execution (never a
 * silent success).
 */
class JdkHttpGeminiTransport implements GeminiTransport {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(120);

    private final String apiKey;
    private final HttpClient httpClient;

    JdkHttpGeminiTransport(String apiKey) {
        this(apiKey, HttpClient.newHttpClient());
    }

    JdkHttpGeminiTransport(String apiKey, HttpClient httpClient) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException("Gemini API key must not be blank");
        }
        this.apiKey = apiKey;
        this.httpClient = httpClient;
    }

    @Override
    public String post(String url, String jsonBody) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
        HttpResponse<String> response =
                httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String body = response.body() == null ? "" : response.body();
            throw new IllegalStateException("Gemini API error HTTP " + response.statusCode() + ": "
                    + body.substring(0, Math.min(body.length(), 500)));
        }
        return response.body();
    }
}
