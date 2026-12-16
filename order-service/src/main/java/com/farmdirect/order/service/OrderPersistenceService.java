package com.farmdirect.order.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.farmdirect.common.messaging.FarmerRatedEvent;
import com.farmdirect.common.messaging.OrderCancelledEvent;
import com.farmdirect.common.messaging.OrderDeliveredEvent;
import com.farmdirect.common.messaging.OrderPlacedEvent;
import com.farmdirect.order.model.Order;
import com.farmdirect.order.model.OrderStatus;
import com.farmdirect.order.model.OutboxEvent;
import com.farmdirect.order.repository.OrderRepository;
import com.farmdirect.order.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderPersistenceService {
    private final OrderRepository orders;
    private final OutboxEventRepository outboxEvents;
    private final ObjectMapper objectMapper;

    @Transactional
    public Order savePlaced(Order order) {
        Order saved = orders.save(order);
        enqueue("order.placed", new OrderPlacedEvent(UUID.randomUUID().toString(), saved.getId(),
                saved.getConsumerId(), saved.getTotalAmount(), Instant.now()));
        return saved;
    }

    @Transactional
    public Order saveStatus(Order order) {
        Order saved = orders.save(order);
        if (saved.getStatus() == OrderStatus.DELIVERED) {
            enqueue("order.delivered", new OrderDeliveredEvent(UUID.randomUUID().toString(),
                    saved.getId(), saved.getConsumerId(), Instant.now()));
        }
        return saved;
    }

    @Transactional
    public Order saveCancelled(Order order) {
        Order saved = orders.save(order);
        enqueue("order.cancelled", new OrderCancelledEvent(UUID.randomUUID().toString(),
                saved.getId(), saved.getConsumerId(), Instant.now()));
        return saved;
    }

    @Transactional
    public Order saveRated(Order order, Set<Long> farmerIds, double value) {
        Order saved = orders.save(order);
        for (Long farmerId : farmerIds) {
            enqueue("farmer.rated", new FarmerRatedEvent(UUID.randomUUID().toString(), saved.getId(),
                    saved.getConsumerId(), farmerId, value, Instant.now()));
        }
        return saved;
    }

    private void enqueue(String routingKey, Object event) {
        try {
            OutboxEvent outbox = new OutboxEvent();
            outbox.setEventId(eventId(event));
            outbox.setEventType(event.getClass().getName());
            outbox.setRoutingKey(routingKey);
            outbox.setPayload(objectMapper.writeValueAsString(event));
            outboxEvents.save(outbox);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize outbox event", e);
        }
    }

    private String eventId(Object event) {
        return switch (event) {
            case OrderPlacedEvent placed -> placed.eventId();
            case OrderCancelledEvent cancelled -> cancelled.eventId();
            case OrderDeliveredEvent delivered -> delivered.eventId();
            case FarmerRatedEvent rated -> rated.eventId();
            default -> throw new IllegalArgumentException("Unsupported outbox event type");
        };
    }
}
