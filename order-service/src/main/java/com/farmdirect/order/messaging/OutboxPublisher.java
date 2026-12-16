package com.farmdirect.order.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.farmdirect.common.messaging.FarmerRatedEvent;
import com.farmdirect.common.messaging.OrderCancelledEvent;
import com.farmdirect.common.messaging.OrderDeliveredEvent;
import com.farmdirect.common.messaging.OrderPlacedEvent;
import com.farmdirect.order.model.OutboxEvent;
import com.farmdirect.order.repository.OutboxEventRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class OutboxPublisher {
    private final OutboxEventRepository repository;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;

    public OutboxPublisher(OutboxEventRepository repository, RabbitTemplate rabbitTemplate, ObjectMapper objectMapper) {
        this.repository = repository;
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
        this.rabbitTemplate.setMandatory(true);
    }

    @Scheduled(fixedDelay = 1000)
    public void publishPendingEvents() {
        for (OutboxEvent event : repository.findTop50ByPublishedAtIsNullOrderByCreatedAtAsc()) {
            try {
                Object payload = deserialize(event);
                CorrelationData correlation = new CorrelationData(event.getEventId());
                rabbitTemplate.convertAndSend("farmdirect.orders", event.getRoutingKey(), payload, correlation);
                CorrelationData.Confirm confirm = correlation.getFuture().get(10, TimeUnit.SECONDS);
                if (!confirm.isAck()) {
                    throw new IllegalStateException("Broker negatively acknowledged publish: " + confirm.getReason());
                }
                if (correlation.getReturned() != null) {
                    throw new IllegalStateException("Message was returned as unroutable: "
                            + correlation.getReturned().getReplyText());
                }
                event.setPublishedAt(Instant.now());
                repository.save(event);
                log.info("Published outbox event id={} routingKey={}", event.getEventId(), event.getRoutingKey());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                log.warn("Outbox publish was interrupted for event {}; it will be retried", event.getEventId(),
                        interrupted);
                return;
            } catch (Exception failure) {
                log.warn("Outbox event {} could not be published; it will be retried", event.getEventId(), failure);
            }
        }
    }

    private Object deserialize(OutboxEvent event) {
        try {
            return switch (event.getEventType()) {
                case "com.farmdirect.common.messaging.OrderPlacedEvent" ->
                    objectMapper.readValue(event.getPayload(), OrderPlacedEvent.class);
                case "com.farmdirect.common.messaging.OrderCancelledEvent" ->
                    objectMapper.readValue(event.getPayload(), OrderCancelledEvent.class);
                case "com.farmdirect.common.messaging.OrderDeliveredEvent" ->
                    objectMapper.readValue(event.getPayload(), OrderDeliveredEvent.class);
                case "com.farmdirect.common.messaging.FarmerRatedEvent" ->
                    objectMapper.readValue(event.getPayload(), FarmerRatedEvent.class);
                default -> throw new IllegalArgumentException("Unknown outbox event type: " + event.getEventType());
            };
        } catch (RuntimeException failure) {
            throw new IllegalStateException("Could not deserialize outbox event " + event.getEventId(), failure);
        } catch (com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw new IllegalStateException("Could not deserialize outbox event " + event.getEventId(), failure);
        }
    }
}
