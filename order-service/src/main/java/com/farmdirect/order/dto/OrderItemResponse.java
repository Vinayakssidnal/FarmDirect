package com.farmdirect.order.dto;

import java.math.BigDecimal;

import com.farmdirect.order.model.OrderItem;

public record OrderItemResponse(String productId, String productName, Long farmerId, BigDecimal pricePerKg,
                                double quantity, BigDecimal lineTotal) {

    public static OrderItemResponse from(OrderItem i) {
        return new OrderItemResponse(i.getProductId(), i.getProductName(), i.getFarmerId(), i.getPricePerKg(),
                i.getQuantity(), i.getLineTotal());
    }
}
