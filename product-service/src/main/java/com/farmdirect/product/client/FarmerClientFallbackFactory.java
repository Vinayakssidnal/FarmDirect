package com.farmdirect.product.client;

import java.util.List;

import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import com.farmdirect.product.config.FeignErrors;

/**
 * Runs when the call fails or the circuit is open. Business errors from farmer-service (404 etc.) are passed
 * through; infrastructure problems become a 503 instead of leaking a stack trace.
 */
@Component
public class FarmerClientFallbackFactory implements FallbackFactory<FarmerClient> {

    @Override
    public FarmerClient create(Throwable cause) {
        return new FarmerClient() {
            @Override
            public FarmerDto getFarmer(Long id) {
                throw FeignErrors.translate("farmer-service", cause);
            }

            @Override
            public FarmerDto getFarmerForEligibility(Long id, String diagnosticId) {
                throw FeignErrors.translate("farmer-service", cause);
            }

            @Override
            public List<FarmerDto> listFarmers() {
                throw FeignErrors.translate("farmer-service", cause);
            }
        };
    }
}
