package com.farmdirect.auth.dto;

import com.farmdirect.auth.model.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class AuthRequests {
    private AuthRequests() {}
    public record Register(@Email @NotBlank String email, @NotBlank @Size(min=8,max=72) String password, @NotNull Role role) {}
    public record Login(@Email @NotBlank String email, @NotBlank String password) {}
    public record ProfileLink(@NotNull @Positive Long profileId) {}
    public record Token(String accessToken, String tokenType, long expiresIn, String role, String email) {}
}
