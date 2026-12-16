package com.farmdirect.product.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.farmdirect.product.dto.ProductRequest;
import com.farmdirect.product.dto.ProductResponse;
import com.farmdirect.product.dto.ProductUpdateRequest;
import com.farmdirect.product.dto.FarmerEligibilityResponse;
import com.farmdirect.product.dto.StockAdditionRequest;
import com.farmdirect.product.service.ProductService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductResponse create(@Valid @RequestBody ProductRequest request,
                                  @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                                  @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        if (!"FARMER".equals(role) || profileId == null || !profileId.equals(request.farmerId()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Farmers may only create listings for their own profile");
        return service.create(request);
    }

    @GetMapping
    public List<ProductResponse> list(@RequestParam(value = "category", required = false) String category,
                                      @RequestParam(value = "farmerId", required = false) Long farmerId) {
        return service.list(category, farmerId);
    }

    @GetMapping("/farmers/{farmerId}/eligibility")
    public FarmerEligibilityResponse farmerEligibility(
            @PathVariable("farmerId") Long farmerId,
            @RequestHeader(value = "X-FarmDirect-Role", required = false) String role) {
        if (!"ADMIN".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access is required");
        }
        return service.checkFarmerEligibility(farmerId);
    }

    @GetMapping("/{id}")
    public ProductResponse get(@PathVariable("id") String id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    public ProductResponse update(@PathVariable("id") String id, @Valid @RequestBody ProductUpdateRequest request,
                                  @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                                  @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        requireOwner(id, role, profileId);
        return service.update(id, request);
    }

    @PatchMapping("/{id}/stock")
    public ProductResponse addStock(@PathVariable("id") String id, @Valid @RequestBody StockAdditionRequest request,
                                    @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                                    @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        requireOwner(id, role, profileId);
        return service.addStock(id, request.quantity());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archive(@PathVariable("id") String id,
                        @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                        @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        requireOwner(id, role, profileId);
        service.archive(id);
    }

    /** Called by order-service when an order is placed. */
    @PutMapping("/{id}/reserve")
    public ProductResponse reserve(@PathVariable("id") String id, @RequestParam("quantity") double quantity,
                                   @RequestParam("reservationId") String reservationId) {
        return service.reserve(id, quantity, reservationId);
    }

    /** Called by order-service when an order is cancelled or fails part-way. */
    @PutMapping("/{id}/release")
    public ProductResponse release(@PathVariable("id") String id, @RequestParam("quantity") double quantity,
                                   @RequestParam("reservationId") String reservationId) {
        return service.release(id, quantity, reservationId);
    }

    @PutMapping("/{id}/release-legacy")
    public ProductResponse releaseLegacy(@PathVariable("id") String id, @RequestParam("quantity") double quantity,
                                         @RequestParam("releaseId") String releaseId) {
        return service.releaseLegacy(id, quantity, releaseId);
    }

    private void requireOwner(String id, String role, Long profileId) {
        ProductResponse product = service.get(id);
        if (!"ADMIN".equals(role) && (!"FARMER".equals(role) || profileId == null || !profileId.equals(product.farmerId()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Farmers may only manage their own listings");
        }
    }
}
