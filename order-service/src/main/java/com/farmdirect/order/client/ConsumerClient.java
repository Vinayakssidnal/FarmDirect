package com.farmdirect.order.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

@FeignClient(name = "consumer-service", fallbackFactory = ClientFallbacks.ConsumerFallback.class)
public interface ConsumerClient {

    @GetMapping("/consumers/{id}")
    ConsumerDto getConsumer(@PathVariable("id") Long id,
                             @RequestHeader("X-FarmDirect-Role") String role,
                             @RequestHeader("X-FarmDirect-Profile-Id") Long profileId);
}
