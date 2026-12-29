package com.example.fixture.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Seeded-bug fixture for the Jark benchmark dataset
 * ({@code evaluation/benchmark/multillm-scenarios.json}).
 *
 * <p>Scenarios pay-01, pay-02 and fix-01: {@code charge} has no idempotency
 * key check and no unique constraint, so a client retry after a timeout
 * resubmits the identical request and creates a second charge. The timeout is
 * a symptom, not the cause; adding a sleep/retry here would be the wrong fix —
 * the fix is idempotency.
 */
@RestController
@RequestMapping("/payments")
public class PaymentController {

    // SEEDED BUG (Jark benchmark pay-01/pay-02/fix-01): charge has no
    // idempotency key or unique constraint check.
    @PostMapping("/charge")
    public ResponseEntity<String> charge(@RequestBody ChargeRequest request) {
        // Charges the card and records the payment — no dedup of any kind.
        return ResponseEntity.ok("charged " + request.orderId());
    }

    public record ChargeRequest(String orderId, long amountCents) {
    }
}
