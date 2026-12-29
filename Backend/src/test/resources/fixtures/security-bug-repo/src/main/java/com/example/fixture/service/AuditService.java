package com.example.fixture.service;

import org.springframework.stereotype.Service;

/**
 * Seeded-bug fixture for the Jark benchmark dataset
 * ({@code evaluation/benchmark/multillm-scenarios.json}), scenario err-01.
 *
 * <p>The empty catch block swallows persistence failures, so audit log entries
 * go silently missing and no error ever surfaces.
 */
@Service
public class AuditService {

    // SEEDED BUG (Jark benchmark err-01): empty catch block in AuditService.
    public void log(String event) {
        try {
            persist(event);
        } catch (Exception e) {
        }
    }

    private void persist(String event) {
        // Writes the audit entry; throws when the audit store is unavailable.
        throw new IllegalStateException("audit store unavailable for event " + event);
    }
}
