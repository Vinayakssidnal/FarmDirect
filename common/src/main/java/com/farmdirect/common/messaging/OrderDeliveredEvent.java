package com.farmdirect.common.messaging;

import java.time.Instant;

public record OrderDeliveredEvent(String eventId, Long orderId, Long consumerId, Instant occurredAt) {}
