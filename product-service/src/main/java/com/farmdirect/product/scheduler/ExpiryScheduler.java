package com.farmdirect.product.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.farmdirect.product.service.ProductService;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class ExpiryScheduler {

    private static final Logger log = LoggerFactory.getLogger(ExpiryScheduler.class);

    private final ProductService productService;

    /** Hourly: fresh produce past its expiry date stops being listed. */
    @Scheduled(cron = "0 0 * * * *")
    public void expire() {
        int count = productService.expireStaleProducts();
        if (count > 0) {
            log.info("Marked {} product(s) as EXPIRED", count);
        }
    }
}
