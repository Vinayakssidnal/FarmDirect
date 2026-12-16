package com.farmdirect.product.client;

public record FarmerDto(Long id, String name, String seedKey, boolean verified, boolean active) {
}
