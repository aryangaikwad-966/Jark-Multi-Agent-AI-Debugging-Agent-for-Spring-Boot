package com.example.fixture.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.fixture.model.Order;
import com.example.fixture.model.OrderItem;
import com.example.fixture.repository.ItemRepository;
import com.example.fixture.repository.OrderRepository;

/**
 * Seeded-bug fixture for the Jark benchmark dataset
 * ({@code evaluation/benchmark/multillm-scenarios.json}).
 *
 * <p>Scenarios: tx-01 (missing transaction boundary), tx-02 (self-invocation
 * bypasses the Spring proxy), jpa-01 (N+1 via LAZY {@code getItems()} in a
 * loop), jpa-02 (entity with a lazy collection returned outside any
 * transaction).
 *
 * <p>This fixture is a parse/inspect corpus for the benchmark, not a runnable
 * application (there is no {@code @SpringBootApplication} class here).
 */
@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final ItemRepository itemRepository;

    public OrderService(OrderRepository orderRepository, ItemRepository itemRepository) {
        this.orderRepository = orderRepository;
        this.itemRepository = itemRepository;
    }

    // SEEDED BUG (Jark benchmark tx-01): multiple repository saves with no
    // transaction boundary — under load the order can persist while its line
    // items are lost.
    public Order createOrder(Order order, List<OrderItem> items) {
        Order saved = orderRepository.save(order);
        itemRepository.saveAll(items);
        return saved;
    }

    public void processOrder(Long orderId, int qty) {
        // SEEDED BUG (Jark benchmark tx-02): self-invocation bypasses the Spring
        // proxy, so updateStock()'s @Transactional never applies and a payment
        // failure after this call does not roll the stock change back.
        this.updateStock(orderId, qty);
        chargePayment(orderId);
    }

    @Transactional
    public void updateStock(Long orderId, int qty) {
        // Decrements stock for the order; expected to roll back on payment failure.
    }

    private void chargePayment(Long orderId) {
        // Payment step that can fail after the stock change above.
        throw new IllegalStateException("payment failed for order " + orderId);
    }

    // SEEDED BUG (Jark benchmark jpa-01): iterates orders calling
    // getItems().size() on a LAZY collection — one query per order (N+1).
    public List<Integer> listOrderItemCounts() {
        List<Order> orders = orderRepository.findAll();
        return orders.stream().map(order -> order.getItems().size()).toList();
    }

    // SEEDED BUG (Jark benchmark jpa-02): returns the Order entity with its lazy
    // items collection outside any transaction — rendering it throws
    // LazyInitializationException. Deliberately not @Transactional: the fix
    // belongs in the service/DTO layer, not in spring.jpa.open-in-view.
    public Order findOrder(Long orderId) {
        return orderRepository.findById(orderId).orElse(null);
    }
}
