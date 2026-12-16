package com.farmdirect.order.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.farmdirect.common.exception.BusinessException;
import com.farmdirect.common.exception.ResourceNotFoundException;
import com.farmdirect.order.client.ConsumerClient;
import com.farmdirect.order.client.ConsumerDto;
import com.farmdirect.order.client.FarmerClient;
import com.farmdirect.order.client.ProductClient;
import com.farmdirect.order.client.ProductDto;
import com.farmdirect.order.dto.OrderRequest;
import com.farmdirect.order.dto.OrderResponse;
import com.farmdirect.order.model.Order;
import com.farmdirect.order.model.OrderItem;
import com.farmdirect.order.model.OrderStatus;
import com.farmdirect.order.repository.OrderRepository;

import lombok.RequiredArgsConstructor;

/**
 * Orchestrates an order across consumer-service, product-service and farmer-service.
 *
 * <p>Deliberately not {@code @Transactional}: remote calls must not hold a database transaction open. Consistency
 * is kept with compensation instead (stock that was reserved is released again if a later step fails).
 */
@Service
@RequiredArgsConstructor
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    /** Allowed forward transitions. Cancellation has its own endpoint. */
    private static final Map<OrderStatus, OrderStatus> NEXT = Map.of(
            OrderStatus.PLACED, OrderStatus.CONFIRMED,
            OrderStatus.CONFIRMED, OrderStatus.SHIPPED,
            OrderStatus.SHIPPED, OrderStatus.DELIVERED);

    private final OrderRepository repository;
    private final ConsumerClient consumerClient;
    private final ProductClient productClient;
    private final FarmerClient farmerClient;
    private final OrderPersistenceService orderPersistence;

    public OrderResponse place(OrderRequest request, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 100) {
            throw new BusinessException("A valid Idempotency-Key header is required", HttpStatus.BAD_REQUEST);
        }
        String fingerprint = fingerprint(request);
        Order existing = repository.findByIdempotencyKey(idempotencyKey).orElse(null);
        if (existing != null) {
            return existingOrder(existing, fingerprint);
        }
        // 1. buyer must exist; we snapshot the delivery address at order time
        ConsumerDto consumer = consumerClient.getConsumer(request.consumerId(), "CONSUMER", request.consumerId());

        // the same product listed twice in one request is treated as one line
        Map<String, Double> wanted = new LinkedHashMap<>();
        request.items().forEach(i -> wanted.merge(i.productId(), i.quantity(), Double::sum));

        Order order = new Order();
        order.setConsumerId(consumer.id());
        order.setIdempotencyKey(idempotencyKey);
        order.setRequestFingerprint(fingerprint);
        order.setConsumerName(consumer.name());
        order.setDeliveryAddress(consumer.address() + ", " + consumer.city());
        order.setPaymentMode(request.paymentMode());

        // 2. reserve stock line by line; remember what was reserved so it can be rolled back
        Map<String, Reservation> reserved = new LinkedHashMap<>();
        try {
            BigDecimal total = BigDecimal.ZERO;
            for (Map.Entry<String, Double> line : wanted.entrySet()) {
                String reservationId = reservationId(idempotencyKey, fingerprint, line.getKey());
                reserved.put(line.getKey(), new Reservation(line.getValue(), reservationId));
                ProductDto product;
                try {
                    product = productClient.reserve(line.getKey(), line.getValue(), reservationId);
                } catch (BusinessException businessFailure) {
                    reserved.remove(line.getKey());
                    throw businessFailure;
                }

                OrderItem item = new OrderItem();
                item.setProductId(product.id());
                item.setReservationId(reservationId);
                item.setProductName(product.name());
                item.setFarmerId(product.farmerId());
                item.setPricePerKg(product.pricePerKg());
                item.setQuantity(line.getValue());
                item.setLineTotal(product.pricePerKg()
                        .multiply(BigDecimal.valueOf(line.getValue()))
                        .setScale(2, RoundingMode.HALF_UP));
                order.addItem(item);
                total = total.add(item.getLineTotal());
            }
            order.setTotalAmount(total);
            order.setStatus(OrderStatus.PLACED);
            Order saved;
            try {
                saved = orderPersistence.savePlaced(order);
            } catch (RuntimeException saveFailure) {
                Order concurrentlySaved = repository.findByIdempotencyKey(idempotencyKey).orElse(null);
                if (concurrentlySaved != null) {
                    return existingOrder(concurrentlySaved, fingerprint);
                }
                throw saveFailure;
            }
            return OrderResponse.from(saved);
        } catch (RuntimeException ex) {
            rollbackReservations(reserved);
            throw ex;
        }
    }

    public OrderResponse get(Long id) {
        return OrderResponse.from(find(id));
    }

    public List<OrderResponse> listByConsumer(Long consumerId) {
        return repository.findByConsumerIdOrderByCreatedAtDesc(consumerId).stream().map(OrderResponse::from).toList();
    }

    public List<OrderResponse> listAll() {
        return repository.findAllByOrderByCreatedAtDesc().stream().map(OrderResponse::from).toList();
    }

    /** Incoming orders for a farmer: every order that contains at least one of their products. */
    public List<OrderResponse> listByFarmer(Long farmerId) {
        return repository.findDistinctByItemsFarmerIdOrderByCreatedAtDesc(farmerId).stream()
                .map(OrderResponse::from).toList();
    }

    public OrderResponse advance(Long id, OrderStatus target) {
        Order order = find(id);
        if (target == OrderStatus.CANCELLED) {
            throw new BusinessException("Use PUT /orders/{id}/cancel to cancel an order", HttpStatus.BAD_REQUEST);
        }
        if (NEXT.get(order.getStatus()) != target) {
            throw new BusinessException("Cannot move order from " + order.getStatus() + " to " + target);
        }
        order.setStatus(target);
        Order saved = orderPersistence.saveStatus(order);
        return OrderResponse.from(saved);
    }

    /**
     * Cancels an order that has not shipped yet and returns the stock. Each item remembers whether its stock was
     * already released, so a retry after a partial failure never releases the same kilograms twice.
     */
    public OrderResponse cancel(Long id) {
        Order order = find(id);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return OrderResponse.from(order);
        }
        if (order.getStatus() != OrderStatus.PLACED && order.getStatus() != OrderStatus.CONFIRMED) {
            throw new BusinessException("An order that is " + order.getStatus() + " can no longer be cancelled");
        }

        for (OrderItem item : order.getItems()) {
            if (!item.isStockReleased()) {
                if (item.getReservationId() == null) {
                    productClient.releaseLegacy(item.getProductId(), item.getQuantity(),
                            "legacy-order-" + order.getId() + "-" + item.getId());
                } else {
                    productClient.release(item.getProductId(), item.getQuantity(), item.getReservationId());
                }
                item.setStockReleased(true);
                // persist progress after every item; keep working on our own instance (save() returns a copy)
                repository.save(order);
            }
        }
        order.setStatus(OrderStatus.CANCELLED);
        return OrderResponse.from(orderPersistence.saveCancelled(order));
    }

    /** One rating (1-5) for every farmer in a delivered order. */
    public OrderResponse rate(Long id, double value, String review) {
        if (value < 1 || value > 5) {
            throw new BusinessException("Rating must be between 1 and 5", HttpStatus.BAD_REQUEST);
        }
        if (review != null && review.length() > 1000) {
            throw new BusinessException("Review must be 1000 characters or fewer", HttpStatus.BAD_REQUEST);
        }
        Order order = find(id);
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new BusinessException("Only delivered orders can be rated");
        }
        if (order.isRated()) {
            throw new BusinessException("This order has already been rated");
        }

        Set<Long> farmerIds = order.getItems().stream().map(OrderItem::getFarmerId).collect(Collectors.toSet());
        farmerIds.forEach(farmerId -> farmerClient.rate(farmerId, value));

        order.setRated(true);
        order.setRatingReview(review == null || review.isBlank() ? null : review.trim());
        Order saved = orderPersistence.saveRated(order, farmerIds, value);
        return OrderResponse.from(saved);
    }

    private void rollbackReservations(Map<String, Reservation> reserved) {
        List<String> failed = new ArrayList<>();
        reserved.forEach((productId, reservation) -> {
            try {
                productClient.release(productId, reservation.quantity(), reservation.id());
            } catch (RuntimeException e) {
                failed.add(productId);
                log.error("Could not release {} kg of product {} while rolling back an order",
                        reservation.quantity(), productId, e);
            }
        });
        if (!failed.isEmpty()) {
            log.error("Manual stock correction needed for products {}", failed);
        }
    }

    private OrderResponse existingOrder(Order order, String fingerprint) {
        if (!fingerprint.equals(order.getRequestFingerprint())) {
            throw new BusinessException("Idempotency-Key was already used for a different order", HttpStatus.CONFLICT);
        }
        return OrderResponse.from(order);
    }

    private String fingerprint(OrderRequest request) {
        Map<String, BigDecimal> quantities = new java.util.TreeMap<>();
        request.items().forEach(item -> quantities.merge(item.productId(),
                BigDecimal.valueOf(item.quantity()), BigDecimal::add));
        String canonicalItems = quantities.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue().stripTrailingZeros().toPlainString())
                .collect(Collectors.joining("&"));
        String canonical = request.consumerId() + "|" + request.paymentMode() + "|" + canonicalItems;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    private String reservationId(String idempotencyKey, String fingerprint, String productId) {
        return UUID.nameUUIDFromBytes(
                (idempotencyKey + "|" + fingerprint + "|" + productId).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private record Reservation(double quantity, String id) {
    }

    private Order find(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id " + id));
    }
}
