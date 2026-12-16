package com.farmdirect.order.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.farmdirect.order.model.OutboxEvent;
import com.farmdirect.order.repository.OutboxEventRepository;

class OutboxPublisherTest {
    private OutboxEventRepository repository;
    private RabbitTemplate rabbitTemplate;
    private OutboxPublisher publisher;
    private OutboxEvent event;
    private final AtomicReference<java.util.function.Consumer<CorrelationData>> confirmation = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        repository = org.mockito.Mockito.mock(OutboxEventRepository.class);
        rabbitTemplate = org.mockito.Mockito.mock(RabbitTemplate.class, invocation -> {
            if (invocation.getMethod().getName().equals("convertAndSend")) {
                CorrelationData correlation = invocation.getArgument(3);
                confirmation.get().accept(correlation);
            }
            return null;
        });
        publisher = new OutboxPublisher(repository, rabbitTemplate, new ObjectMapper().findAndRegisterModules());
        event = new OutboxEvent();
        event.setEventId("evt-1");
        event.setEventType("com.farmdirect.common.messaging.OrderPlacedEvent");
        event.setRoutingKey("order.placed");
        event.setPayload("{\"eventId\":\"evt-1\",\"orderId\":1,\"consumerId\":1,\"totalAmount\":1.00,\"occurredAt\":\"2026-01-01T00:00:00Z\"}");
        when(repository.findTop50ByPublishedAtIsNullOrderByCreatedAtAsc()).thenReturn(List.of(event));
    }

    @Test
    void marksEventPublishedOnlyAfterPositiveBrokerConfirmation() {
        confirm(correlation -> correlation.getFuture().complete(new CorrelationData.Confirm(true, null)));

        publisher.publishPendingEvents();

        assertThat(event.getPublishedAt()).isNotNull();
        verify(repository).save(event);
    }

    @Test
    void leavesEventPendingAfterNegativeConfirmation() {
        confirm(correlation -> correlation.getFuture().complete(new CorrelationData.Confirm(false, "nack")));

        publisher.publishPendingEvents();

        assertThat(event.getPublishedAt()).isNull();
        verify(repository, never()).save(event);
    }

    @Test
    void leavesUnroutableEventPendingEvenIfBrokerConfirmsIt() {
        confirm(correlation -> {
            correlation.setReturned(new ReturnedMessage(new Message(new byte[0]), 312, "NO_ROUTE",
                    "farmdirect.orders", "order.placed"));
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
        });

        publisher.publishPendingEvents();

        assertThat(event.getPublishedAt()).isNull();
        verify(repository, never()).save(event);
    }

    @Test
    void retriesAnUnconfirmedSendOnTheNextPublisherPass() {
        AtomicInteger attempts = new AtomicInteger();
        confirm(correlation -> {
            if (attempts.incrementAndGet() == 1) {
                throw new IllegalStateException("broker unavailable");
            }
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
        });

        publisher.publishPendingEvents();
        assertThat(event.getPublishedAt()).isNull();

        publisher.publishPendingEvents();

        assertThat(event.getPublishedAt()).isNotNull();
        verify(repository, times(1)).save(event);
    }

    private void confirm(java.util.function.Consumer<CorrelationData> completion) {
        confirmation.set(completion);
    }
}
