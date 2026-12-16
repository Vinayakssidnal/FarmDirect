package com.farmdirect.consumer.model;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "processed_order_events")
@Getter @Setter @NoArgsConstructor
public class ProcessedOrderEvent {
    @Id private String eventId;
    private Long orderId;
    private Long consumerId;
    private BigDecimal totalAmount;
    private Instant occurredAt;
}
