package com.example.fixture.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Seeded-bug fixture for the Jark benchmark dataset
 * ({@code evaluation/benchmark/multillm-scenarios.json}), scenario di-01.
 *
 * <p>ServiceA depends on ServiceB and ServiceB depends on ServiceA, both via
 * field injection — the application fails to start with
 * {@code BeanCurrentlyInCreationException}. This pair is never booted: the
 * fixture is a parse/inspect corpus with no {@code @SpringBootApplication}
 * class, and the circular dependency is the defect under test.
 */
@Service
public class ServiceA {

    @Autowired
    private ServiceB serviceB;

    public String describe() {
        return "A using " + serviceB.describe();
    }
}
