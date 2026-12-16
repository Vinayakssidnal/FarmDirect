package com.farmdirect.farmer.dto;

import com.farmdirect.farmer.model.Farmer;

public record FarmerResponse(
        Long id,
        String name,
        String phone,
        String village,
        String district,
        String farmType,
        String seedKey,
        boolean verified,
        boolean active,
        double rating,
        int ratingCount) {

    public static FarmerResponse from(Farmer f) {
        return new FarmerResponse(f.getId(), f.getName(), f.getPhone(), f.getVillage(), f.getDistrict(),
                f.getFarmType(), f.getSeedKey(), f.isVerified(), f.isActive(), f.getRating(), f.getRatingCount());
    }
}
