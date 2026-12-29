package com.example.fixture.controller;

import java.security.Principal;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Seeded-bug fixture for the Jark benchmark dataset
 * ({@code evaluation/benchmark/multillm-scenarios.json}), scenario multi-01 (defect 1
 * of 2).
 *
 * <p>Guest checkout rejects a null principal instead of handling guest users —
 * one of two independent defects in the checkout flow (the other is
 * {@link WebhookController}'s signature check).
 */
@RestController
@RequestMapping("/checkout")
public class GuestCheckoutController {

    // SEEDED BUG (Jark benchmark multi-01): GuestCheckoutController rejects
    // null principal instead of allowing guest checkout.
    @PostMapping("/guest")
    public ResponseEntity<String> guestCheckout(Principal principal) {
        if (principal == null) {
            return ResponseEntity.status(401).body("guest checkout not allowed");
        }
        return ResponseEntity.ok("guest checkout for " + principal.getName());
    }
}
