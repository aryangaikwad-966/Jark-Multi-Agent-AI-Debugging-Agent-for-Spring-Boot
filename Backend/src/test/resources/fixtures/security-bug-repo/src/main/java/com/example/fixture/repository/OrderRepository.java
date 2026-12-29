package com.example.fixture.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.fixture.model.Order;

/** Fixture repository for benchmark scenarios tx-01, jpa-01 and jpa-02. */
public interface OrderRepository extends JpaRepository<Order, Long> {
}
