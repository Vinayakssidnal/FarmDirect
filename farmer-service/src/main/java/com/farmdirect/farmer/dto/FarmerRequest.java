package com.farmdirect.farmer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record FarmerRequest(
        @NotBlank String name,
        @NotBlank @Pattern(regexp = "\\d{10}", message = "must be a 10 digit number") String phone,
        String village,
        @NotBlank String district,
        String farmType) {
}
