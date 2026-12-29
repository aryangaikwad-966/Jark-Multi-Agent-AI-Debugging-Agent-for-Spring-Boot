package com.example.fixture.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Seeded-bug fixture for the Jark benchmark dataset
 * ({@code evaluation/benchmark/multillm-scenarios.json}), scenario di-01.
 *
 * <p>ServiceB depends on ServiceA and ServiceA depends on ServiceB, both via
 * field injection — the application fails to start with
 * {@code BeanCurrentlyInCreationException}. See {@link ServiceA}: the fixture
 * is never booted, the circular dependency is the defect under test.
 */
@Service
public class ServiceB {

    @Autowired
    private ServiceA serviceA;

    public String describe() {
        return "B";
    }

    public ServiceA serviceA() {
        return serviceA;
    }
}
