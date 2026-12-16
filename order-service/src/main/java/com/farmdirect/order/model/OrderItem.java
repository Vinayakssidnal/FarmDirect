package com.farmdirect.order.model;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "order_items")
@Getter
@Setter
@NoArgsConstructor
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private Order order;

    /** MongoDB id of the product (owned by product-service). */
    @Column(nullable = false)
    private String productId;

    @Column(length = 100)
    private String reservationId;

    private String productName;

    private Long farmerId;

    @Column(precision = 10, scale = 2)
    private BigDecimal pricePerKg;

    private double quantity;

    @Column(precision = 12, scale = 2)
    private BigDecimal lineTotal;

    /** Set once the reserved stock has been returned to product-service (cancellation). Makes cancel retry-safe. */
    private boolean stockReleased;
}
