package com.farmdirect.consumer.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ConsumerRequest(
        @NotBlank String name,
        @NotBlank @Email String email,
        @Pattern(regexp = "\\d{10}", message = "must be a 10 digit number") String phone,
        @NotBlank String address,
        @NotBlank String city) {
}
