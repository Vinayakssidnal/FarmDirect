package com.farmdirect.order.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "product-service", fallbackFactory = ClientFallbacks.ProductFallback.class)
public interface ProductClient {

    @PutMapping("/products/{id}/reserve")
    ProductDto reserve(@PathVariable("id") String id, @RequestParam("quantity") double quantity,
                       @RequestParam("reservationId") String reservationId);

    @PutMapping("/products/{id}/release")
    ProductDto release(@PathVariable("id") String id, @RequestParam("quantity") double quantity,
                       @RequestParam("reservationId") String reservationId);

    @PutMapping("/products/{id}/release-legacy")
    ProductDto releaseLegacy(@PathVariable("id") String id, @RequestParam("quantity") double quantity,
                             @RequestParam("releaseId") String releaseId);
}
