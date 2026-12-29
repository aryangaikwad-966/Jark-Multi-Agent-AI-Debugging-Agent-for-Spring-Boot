package com.example.fixture.model;

import java.util.List;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;

/**
 * Seeded-bug fixture for the Jark benchmark dataset
 * ({@code evaluation/benchmark/multillm-scenarios.json}).
 *
 * <p>Scenario jpa-01: {@code items} is LAZY, and
 * {@code OrderService.listOrderItemCounts} iterates orders calling
 * {@code getItems().size()} — one query per order (N+1). Scenario jpa-02:
 * {@code OrderController.getOrder} returns this entity outside any
 * transaction, so rendering the lazy collection throws
 * {@code LazyInitializationException}.
 */
@Entity
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // SEEDED BUG (Jark benchmark jpa-01): LAZY items fetched per order in a loop.
    @OneToMany(mappedBy = "order", fetch = FetchType.LAZY)
    private List<OrderItem> items;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public List<OrderItem> getItems() {
        return items;
    }

    public void setItems(List<OrderItem> items) {
        this.items = items;
    }
}
