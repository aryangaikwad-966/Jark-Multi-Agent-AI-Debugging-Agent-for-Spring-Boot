package com.example.fixture.client;

/**
 * Seeded-bug fixture for the Jark benchmark dataset
 * ({@code evaluation/benchmark/multillm-scenarios.json}), scenario pay-02.
 *
 * <p>On a timeout the client retries by resubmitting the identical request —
 * with no server-side idempotency key check
 * ({@code PaymentController.charge}) this creates a duplicate charge. The
 * timeout is a symptom, not the cause.
 */
public class PaymentClient {

    private final PaymentGateway gateway;

    public PaymentClient(PaymentGateway gateway) {
        this.gateway = gateway;
    }

    /**
     * Charges the order, retrying up to three times on timeout. The retry
     * resubmits the identical request with no idempotency key, so each retry
     * that reaches the server after the first creates a second charge.
     */
    public String chargeWithRetry(String orderId, long amountCents) {
        RuntimeException lastFailure = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                // SEEDED BUG (Jark benchmark pay-02): client retry logic
                // resubmits identical request — no idempotency key is sent.
                return gateway.charge(orderId, amountCents);
            } catch (PaymentTimeoutException e) {
                lastFailure = e;
            }
        }
        throw lastFailure;
    }

    /** Minimal gateway abstraction so the retry behaviour is readable without a network. */
    public interface PaymentGateway {
        String charge(String orderId, long amountCents);
    }

    /** Thrown when the gateway does not answer in time (client-side timeout). */
    public static class PaymentTimeoutException extends RuntimeException {
        public PaymentTimeoutException(String message) {
            super(message);
        }
    }
}
