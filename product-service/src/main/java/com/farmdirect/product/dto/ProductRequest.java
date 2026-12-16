package com.farmdirect.product.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Positive;

public record ProductRequest(
        @NotNull Long farmerId,
        @NotBlank String name,
        String description,
        @NotBlank String category,
        @NotNull @DecimalMin(value = "0.01", message = "must be at least 0.01") BigDecimal pricePerKg,
        @NotNull @Positive Double quantity,
        @NotNull @PastOrPresent(message = "harvest date cannot be in the future") LocalDate harvestDate,
        @Min(value = 1, message = "must be at least 1 day") Integer shelfLifeDays) {
}
