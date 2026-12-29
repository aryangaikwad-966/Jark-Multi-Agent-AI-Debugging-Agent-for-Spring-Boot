package com.example.fixture.service;

import org.springframework.stereotype.Service;

import com.example.fixture.model.Product;
import com.example.fixture.repository.ProductRepository;

/**
 * Seeded-bug fixture for the Jark benchmark dataset
 * ({@code evaluation/benchmark/multillm-scenarios.json}), scenario conc-01.
 *
 * <p>Read-modify-write on stock quantity with no optimistic locking
 * ({@code Product} has no {@code @Version}) and no atomic update, so
 * concurrent orders drive the count negative (lost update).
 */
@Service
public class InventoryService {

    private final ProductRepository productRepository;

    public InventoryService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    // SEEDED BUG (Jark benchmark conc-01): read-modify-write without locking.
    public void decreaseStock(Long productId, int qty) {
        Product product = productRepository.findById(productId).orElseThrow();
        int stock = product.getStock() - qty;
        product.setStock(stock);
        productRepository.save(product);
    }
}
