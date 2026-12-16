package com.farmdirect.order.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.farmdirect.order.model.Order;

public interface OrderRepository extends JpaRepository<Order, Long> {
    java.util.Optional<Order> findByIdempotencyKey(String idempotencyKey);

    List<Order> findByConsumerIdOrderByCreatedAtDesc(Long consumerId);

    List<Order> findAllByOrderByCreatedAtDesc();

    /** Orders that contain at least one item sold by the given farmer. */
    List<Order> findDistinctByItemsFarmerIdOrderByCreatedAtDesc(Long farmerId);
}
