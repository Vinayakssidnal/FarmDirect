package com.farmdirect.order.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.farmdirect.order.dto.OrderRequest;
import com.farmdirect.order.dto.OrderResponse;
import com.farmdirect.order.model.OrderStatus;
import com.farmdirect.order.service.OrderService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse place(@Valid @RequestBody OrderRequest request,
                               @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                               @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                               @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        if (!"CONSUMER".equals(role) || profileId == null || !profileId.equals(request.consumerId()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Orders can only be placed for the signed-in consumer");
        return service.place(request, idempotencyKey);
    }

    @GetMapping("/{id}")
    public OrderResponse get(@PathVariable("id") Long id,
                             @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                             @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        OrderResponse order = service.get(id);
        requireOrderAccess(order, role, profileId);
        return order;
    }

    /** A consumer's order history. */
    @GetMapping
    public List<OrderResponse> byConsumer(@RequestParam("consumerId") Long consumerId,
                                          @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                                          @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        if (!"ADMIN".equals(role) && (!"CONSUMER".equals(role) || profileId == null || !profileId.equals(consumerId)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Consumers may only view their own orders");
        return service.listByConsumer(consumerId);
    }

    @GetMapping("/admin")
    public List<OrderResponse> allForAdmin(
            @RequestHeader(value = "X-FarmDirect-Role", required = false) String role) {
        if (!"ADMIN".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only administrators may view all orders");
        }
        return service.listAll();
    }

    /** Incoming orders for a farmer. */
    @GetMapping("/farmer/{farmerId}")
    public List<OrderResponse> byFarmer(@PathVariable("farmerId") Long farmerId,
                                        @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                                        @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        if (!"ADMIN".equals(role) && (!"FARMER".equals(role) || profileId == null || !profileId.equals(farmerId)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Farmers may only view their own orders");
        return service.listByFarmer(farmerId);
    }

    /** PLACED -> CONFIRMED -> SHIPPED -> DELIVERED. */
    @PutMapping("/{id}/status")
    public OrderResponse advance(@PathVariable("id") Long id, @RequestParam("value") OrderStatus value,
                                 @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                                 @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        requireFarmerOrder(id, role, profileId);
        return service.advance(id, value);
    }

    @PutMapping("/{id}/cancel")
    public OrderResponse cancel(@PathVariable("id") Long id,
                                @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                                @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        requireConsumerOrder(id, role, profileId);
        return service.cancel(id);
    }

    @PutMapping("/{id}/rate")
    public OrderResponse rate(@PathVariable("id") Long id, @RequestParam("value") double value,
                             @RequestParam(value = "review", required = false) String review,
                             @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                             @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        requireConsumerOrder(id, role, profileId);
        return service.rate(id, value, review);
    }

    private void requireConsumerOrder(Long id, String role, Long profileId) {
        OrderResponse order = service.get(id);
        if (!"ADMIN".equals(role) && (!"CONSUMER".equals(role) || profileId == null || !profileId.equals(order.consumerId())))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Consumers may only change their own orders");
    }

    private void requireFarmerOrder(Long id, String role, Long profileId) {
        OrderResponse order = service.get(id);
        boolean ownsLine = profileId != null && order.items().stream().anyMatch(item -> profileId.equals(item.farmerId()));
        if (!"ADMIN".equals(role) && (!"FARMER".equals(role) || !ownsLine))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Farmers may only update orders containing their produce");
    }

    private void requireOrderAccess(OrderResponse order, String role, Long profileId) {
        boolean consumerOwns = "CONSUMER".equals(role) && profileId != null && profileId.equals(order.consumerId());
        boolean farmerOwns = "FARMER".equals(role) && profileId != null && order.items().stream().anyMatch(item -> profileId.equals(item.farmerId()));
        if (!"ADMIN".equals(role) && !consumerOwns && !farmerOwns)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This order does not belong to the signed-in account");
    }
}
