package com.farmdirect.product.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record StockAdditionRequest(@NotNull @Positive Double quantity) {
}
