package com.farmdirect.order.dto;

import java.util.List;

import com.farmdirect.order.model.PaymentMode;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public record OrderRequest(
        @NotNull Long consumerId,
        @NotNull PaymentMode paymentMode,
        @NotEmpty @Valid List<OrderItemRequest> items) {
}
