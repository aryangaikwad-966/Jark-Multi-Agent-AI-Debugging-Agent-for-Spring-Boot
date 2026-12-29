package com.example.Jark.agent.llm;

import java.io.IOException;

/**
 * Minimal HTTP transport for one Gemini Developer API call. This is the seam
 * that lets {@link GeminiChatModel} be unit-tested without a network: tests
 * supply a stub, production uses {@link JdkHttpGeminiTransport}.
 */
interface GeminiTransport {

    /**
     * POSTs {@code jsonBody} to {@code url} and returns the response body.
     *
     * @throws IOException if the call fails at the transport level
     * @throws InterruptedException if the calling thread is interrupted
     * @throws IllegalStateException if the API answers with a non-2xx status
     */
    String post(String url, String jsonBody) throws IOException, InterruptedException;
}
