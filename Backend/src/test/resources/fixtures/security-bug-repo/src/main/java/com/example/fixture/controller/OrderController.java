package com.example.fixture.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.fixture.model.Order;
import com.example.fixture.service.OrderService;

/**
 * Seeded-bug fixture for the Jark benchmark dataset
 * ({@code evaluation/benchmark/multillm-scenarios.json}), scenario jpa-02.
 *
 * <p>Returns the {@code Order} entity — with its LAZY items collection —
 * outside any transaction, so rendering the response throws
 * {@code LazyInitializationException}. The fix belongs in the service/DTO
 * layer, not in {@code spring.jpa.open-in-view}.
 */
@RestController
@RequestMapping("/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    // SEEDED BUG (Jark benchmark jpa-02): controller returns entity with lazy
    // collection outside @Transactional service method.
    @GetMapping("/{id}")
    public Order getOrder(@PathVariable Long id) {
        return orderService.findOrder(id);
    }

    @GetMapping("/{id}/item-counts")
    public ResponseEntity<java.util.List<Integer>> listOrderItemCounts() {
        return ResponseEntity.ok(orderService.listOrderItemCounts());
    }
}
