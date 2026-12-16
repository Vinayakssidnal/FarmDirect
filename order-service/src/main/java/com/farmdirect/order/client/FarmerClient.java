package com.farmdirect.order.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "farmer-service", fallbackFactory = ClientFallbacks.FarmerFallback.class)
public interface FarmerClient {

    @PutMapping("/farmers/{id}/rating")
    void rate(@PathVariable("id") Long id, @RequestParam("value") double value);
}
