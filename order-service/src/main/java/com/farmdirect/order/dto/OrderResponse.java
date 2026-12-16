package com.farmdirect.order.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import com.farmdirect.order.model.Order;
import com.farmdirect.order.model.OrderStatus;
import com.farmdirect.order.model.PaymentMode;

public record OrderResponse(
        Long id,
        Long consumerId,
        String consumerName,
        String deliveryAddress,
        BigDecimal totalAmount,
        OrderStatus status,
        PaymentMode paymentMode,
        boolean rated,
        String ratingReview,
        LocalDateTime createdAt,
        List<OrderItemResponse> items) {

    public static OrderResponse from(Order o) {
        return new OrderResponse(o.getId(), o.getConsumerId(), o.getConsumerName(), o.getDeliveryAddress(),
                o.getTotalAmount(), o.getStatus(), o.getPaymentMode(), o.isRated(), o.getRatingReview(), o.getCreatedAt(),
                o.getItems().stream().map(OrderItemResponse::from).toList());
    }
}
