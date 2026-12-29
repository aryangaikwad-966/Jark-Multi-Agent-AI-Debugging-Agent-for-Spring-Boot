package com.example.fixture.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Seeded-bug fixture for the Jark benchmark dataset
 * ({@code evaluation/benchmark/multillm-scenarios.json}), scenario multi-01 (defect 2
 * of 2).
 *
 * <p>The payment provider signs webhooks in the {@code X-Webhook-Signature}
 * header, but this controller reads {@code X-Signature} — so the signature
 * check uses the wrong header name and valid webhooks are rejected. This is
 * independent of {@link GuestCheckoutController}'s guest-checkout defect.
 */
@RestController
@RequestMapping("/webhooks")
public class WebhookController {

    // SEEDED BUG (Jark benchmark multi-01): WebhookController signature check
    // uses wrong header name — the provider sends X-Webhook-Signature.
    @PostMapping("/payment")
    public ResponseEntity<String> handleWebhook(
            @RequestHeader("X-Signature") String signature,
            @RequestBody String payload) {
        if (!isValidSignature(signature, payload)) {
            return ResponseEntity.status(401).body("invalid webhook signature");
        }
        return ResponseEntity.ok("webhook accepted");
    }

    private boolean isValidSignature(String signature, String payload) {
        return signature != null && !signature.isBlank();
    }
}
