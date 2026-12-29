package com.example.fixture.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.fixture.model.Product;

/** Fixture repository for benchmark scenario conc-01. */
public interface ProductRepository extends JpaRepository<Product, Long> {
}
