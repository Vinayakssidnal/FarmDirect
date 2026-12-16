package com.farmdirect.product.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.farmdirect.product.model.Product;
import com.farmdirect.product.model.ProductStatus;

public record ProductResponse(
        String id,
        Long farmerId,
        String farmerName,
        String name,
        String description,
        String category,
        BigDecimal pricePerKg,
        double availableQty,
        LocalDate harvestDate,
        LocalDate expiryDate,
        ProductStatus status) {

    public static ProductResponse from(Product p) {
        return new ProductResponse(p.getId(), p.getFarmerId(), p.getFarmerName(), p.getName(), p.getDescription(),
                p.getCategory(), p.getPricePerKg(), p.getAvailableQty(), p.getHarvestDate(), p.getExpiryDate(),
                p.getStatus());
    }
}
