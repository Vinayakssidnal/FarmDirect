package com.farmdirect.product.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Document(collection = "products")
@Getter
@Setter
@NoArgsConstructor
public class Product {

    @Id
    private String id;

    @Indexed
    private Long farmerId;

    private String farmerName;

    private String name;

    private String description;

    @Indexed
    private String category;

    private BigDecimal pricePerKg;

    /** Stock in kilograms. Changed only through atomic reserve / release operations. */
    private double availableQty;

    private List<String> reservationIds = new ArrayList<>();

    private List<String> releasedReservationIds = new ArrayList<>();

    private Map<String, Double> reservationQuantities = new HashMap<>();

    private Map<String, Double> releaseQuantities = new HashMap<>();

    private LocalDate harvestDate;

    private LocalDate expiryDate;

    private ProductStatus status = ProductStatus.AVAILABLE;

    private LocalDateTime createdAt;
}
