package com.farmdirect.consumer.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.farmdirect.consumer.model.ProcessedOrderEvent;
import com.farmdirect.consumer.repository.ProcessedOrderEventRepository;

class OrderEventListenerTest {
    private ProcessedOrderEventRepository repository;
    private OrderEventListener listener;

    @BeforeEach
    void setUp() {
        repository = mock(ProcessedOrderEventRepository.class);
        listener = new OrderEventListener(repository, new ObjectMapper());
    }

    @Test
    void acceptsEpochSecondsTimestampFromRabbitJsonConverter() {
        listener.onOrderEvent(message("""
                {"eventId":"numeric-event","orderId":42,"consumerId":7,"occurredAt":1796212920.7600868}
                """));

        ArgumentCaptor<ProcessedOrderEvent> saved = ArgumentCaptor.forClass(ProcessedOrderEvent.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getOccurredAt())
                .isEqualTo(Instant.ofEpochSecond(1796212920L, 760086800L));
    }

    @Test
    void continuesToAcceptIso8601Timestamps() {
        listener.onOrderEvent(message("""
                {"eventId":"iso-event","orderId":42,"consumerId":7,"occurredAt":"2026-01-01T00:00:00Z"}
                """));

        ArgumentCaptor<ProcessedOrderEvent> saved = ArgumentCaptor.forClass(ProcessedOrderEvent.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getOccurredAt()).isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void ignoresDuplicateEventIds() {
        when(repository.existsById("duplicate-event")).thenReturn(true);

        listener.onOrderEvent(message("""
                {"eventId":"duplicate-event","orderId":42,"consumerId":7,"occurredAt":1796212920.7600868}
                """));

        verify(repository, never()).save(org.mockito.ArgumentMatchers.any(ProcessedOrderEvent.class));
    }

    private Message message(String body) {
        return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }
}
