package com.farmdirect.order.client;

import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import com.farmdirect.order.config.FeignErrors;

/**
 * Fallbacks for every downstream call. Real business answers (404 consumer unknown, 409 insufficient stock) are
 * passed on to the caller; outages and open circuits become a clean 503.
 */
public final class ClientFallbacks {

    private ClientFallbacks() {
    }

    @Component
    public static class ConsumerFallback implements FallbackFactory<ConsumerClient> {
        @Override
        public ConsumerClient create(Throwable cause) {
            return (id, role, profileId) -> {
                throw FeignErrors.translate("consumer-service", cause);
            };
        }
    }

    @Component
    public static class ProductFallback implements FallbackFactory<ProductClient> {
        @Override
        public ProductClient create(Throwable cause) {
            return new ProductClient() {
                @Override
                public ProductDto reserve(String id, double quantity, String reservationId) {
                    throw FeignErrors.translate("product-service", cause);
                }

                @Override
                public ProductDto release(String id, double quantity, String reservationId) {
                    throw FeignErrors.translate("product-service", cause);
                }

                @Override
                public ProductDto releaseLegacy(String id, double quantity, String releaseId) {
                    throw FeignErrors.translate("product-service", cause);
                }
            };
        }
    }

    @Component
    public static class FarmerFallback implements FallbackFactory<FarmerClient> {
        @Override
        public FarmerClient create(Throwable cause) {
            return (id, value) -> {
                throw FeignErrors.translate("farmer-service", cause);
            };
        }
    }
}
