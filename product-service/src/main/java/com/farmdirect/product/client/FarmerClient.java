package com.farmdirect.product.client;

import java.util.List;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

@FeignClient(name = "farmer-service", fallbackFactory = FarmerClientFallbackFactory.class)
public interface FarmerClient {

    @GetMapping("/farmers/{id}")
    FarmerDto getFarmer(@PathVariable("id") Long id);

    @GetMapping("/farmers/{id}")
    FarmerDto getFarmerForEligibility(@PathVariable("id") Long id,
                                      @RequestHeader("X-FarmDirect-Diagnostic-Id") String diagnosticId);

    @GetMapping("/farmers")
    List<FarmerDto> listFarmers();
}
