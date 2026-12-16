package com.farmdirect.auth.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "consumer-service")
public interface ConsumerOwnershipClient {
    @GetMapping("/consumers/{id}/owned-by")
    boolean isOwnedBy(@PathVariable("id") Long id, @RequestParam("email") String email);
}
