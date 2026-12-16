package com.farmdirect.consumer.messaging;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.farmdirect.consumer.model.ProcessedOrderEvent;
import com.farmdirect.consumer.repository.ProcessedOrderEventRepository;
import com.farmdirect.common.messaging.OrderPlacedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Message;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
class OrderEventListener {
    private final ProcessedOrderEventRepository repository;
    private final ObjectMapper objectMapper;

    @RabbitListener(queues = "consumer.order-events")
    @Transactional
    public void onOrderEvent(Message message) {
        try {
            JsonNode event = objectMapper.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
            String eventId = event.path("eventId").asText();
            if (eventId.isBlank()) {
                throw new IllegalArgumentException("Event payload has no eventId");
            }
            if (repository.existsById(eventId)) {
                log.info("Ignoring duplicate order event {}", eventId);
                return;
            }
            ProcessedOrderEvent row = new ProcessedOrderEvent();
            row.setEventId(eventId);
            row.setOrderId(event.path("orderId").isNumber() ? event.path("orderId").longValue() : null);
            row.setConsumerId(event.path("consumerId").isNumber() ? event.path("consumerId").longValue() : null);
            if (event.path("totalAmount").isNumber()) {
                row.setTotalAmount(java.math.BigDecimal.valueOf(event.path("totalAmount").doubleValue()));
            }
            row.setOccurredAt(parseOccurredAt(event.path("occurredAt")));
            repository.save(row);
            log.info("Consumed order event id={} routingKey={} orderId={}", eventId,
                    message.getMessageProperties().getReceivedRoutingKey(), row.getOrderId());
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw new IllegalArgumentException("Invalid order event payload", failure);
        }
    }

    private Instant parseOccurredAt(JsonNode value) {
        if (!value.isNumber()) {
            return Instant.parse(value.asText());
        }

        BigDecimal epochSeconds = value.decimalValue();
        long seconds = epochSeconds.longValue();
        long nanos = epochSeconds.subtract(BigDecimal.valueOf(seconds))
                .movePointRight(9)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
        return Instant.ofEpochSecond(seconds, nanos);
    }
}

@Configuration
class ConsumerRabbitConfig {
    @Bean Jackson2JsonMessageConverter eventMessageConverter() { return new Jackson2JsonMessageConverter(); }
    @Bean DirectExchange consumerOrdersExchange() { return new DirectExchange("farmdirect.orders", true, false); }
    @Bean DirectExchange consumerDeadLetterExchange() { return new DirectExchange("farmdirect.orders.dlx", true, false); }
    @Bean Queue consumerOrderEventsQueue() { return QueueBuilder.durable("consumer.order-events")
            .withArgument("x-dead-letter-exchange", "farmdirect.orders.dlx")
            .withArgument("x-dead-letter-routing-key", "order.dead").build(); }
    @Bean Queue consumerOrderEventsDlq() { return QueueBuilder.durable("consumer.order-events.dlq").build(); }
    @Bean Binding consumerOrderEventsBinding(Queue consumerOrderEventsQueue, DirectExchange consumerOrdersExchange) {
        return BindingBuilder.bind(consumerOrderEventsQueue).to(consumerOrdersExchange).with("order.placed");
    }
    @Bean Binding consumerCancelledEventsBinding(Queue consumerOrderEventsQueue, DirectExchange consumerOrdersExchange) {
        return BindingBuilder.bind(consumerOrderEventsQueue).to(consumerOrdersExchange).with("order.cancelled");
    }
    @Bean Binding consumerDeliveredEventsBinding(Queue consumerOrderEventsQueue, DirectExchange consumerOrdersExchange) {
        return BindingBuilder.bind(consumerOrderEventsQueue).to(consumerOrdersExchange).with("order.delivered");
    }
    @Bean Binding consumerRatedEventsBinding(Queue consumerOrderEventsQueue, DirectExchange consumerOrdersExchange) {
        return BindingBuilder.bind(consumerOrderEventsQueue).to(consumerOrdersExchange).with("farmer.rated");
    }
    @Bean Binding consumerOrderEventsDlqBinding(Queue consumerOrderEventsDlq, DirectExchange consumerDeadLetterExchange) {
        return BindingBuilder.bind(consumerOrderEventsDlq).to(consumerDeadLetterExchange).with("order.dead");
    }
}
