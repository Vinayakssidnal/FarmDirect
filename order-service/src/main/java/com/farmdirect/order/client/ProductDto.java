package com.farmdirect.order.client;

import java.math.BigDecimal;

public record ProductDto(String id, Long farmerId, String name, BigDecimal pricePerKg, double availableQty,
                         String status) {
}
