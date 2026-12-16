package com.farmdirect.common.messaging;

import java.time.Instant;

public record FarmerRatedEvent(String eventId, Long orderId, Long consumerId, Long farmerId, double value, Instant occurredAt) {}
