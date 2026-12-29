package com.example.fixture.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.fixture.model.OrderItem;

/** Fixture repository for benchmark scenario tx-01. */
public interface ItemRepository extends JpaRepository<OrderItem, Long> {
}
