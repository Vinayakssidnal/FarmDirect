package com.farmdirect.common.messaging;

import java.math.BigDecimal;
import java.time.Instant;

public record OrderPlacedEvent(String eventId, Long orderId, Long consumerId, BigDecimal totalAmount, Instant occurredAt) {}
