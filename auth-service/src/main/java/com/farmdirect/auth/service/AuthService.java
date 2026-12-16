package com.farmdirect.auth.service;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.farmdirect.auth.dto.AuthRequests;
import com.farmdirect.auth.client.ConsumerOwnershipClient;
import com.farmdirect.auth.client.FarmerOwnershipClient;
import com.farmdirect.auth.model.AuthUser;
import com.farmdirect.auth.model.Role;
import com.farmdirect.auth.repository.AuthUserRepository;
import lombok.RequiredArgsConstructor;

@Service @RequiredArgsConstructor
public class AuthService {
    private final AuthUserRepository users;
    private final PasswordEncoder passwords;
    private final TokenService tokens;
    private final ConsumerOwnershipClient consumers;
    private final FarmerOwnershipClient farmers;
    public AuthRequests.Token register(AuthRequests.Register request) {
        if (request.role() == null || request.role() == Role.ADMIN) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Self-registration is limited to FARMER or CONSUMER");
        String email = request.email().trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(email)) throw new ResponseStatusException(HttpStatus.CONFLICT,"Email is already registered");
        AuthUser user = new AuthUser(); user.setEmail(email); user.setPasswordHash(passwords.encode(request.password())); user.setRole(request.role());
        return response(users.save(user));
    }
    public AuthRequests.Token login(AuthRequests.Login request) {
        AuthUser user = users.findByEmailIgnoreCase(request.email().trim()).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid email or password"));
        if (!user.isEnabled() || !passwords.matches(request.password(),user.getPasswordHash())) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid email or password");
        return response(user);
    }
    public AuthRequests.Token linkProfile(String email, Long profileId) {
        AuthUser user = users.findByEmailIgnoreCase(email).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (user.getRole() == Role.CONSUMER && !consumers.isOwnedBy(profileId, user.getEmail())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Consumer profile is not owned by this account");
        }
        if (user.getRole() == Role.FARMER && !farmers.isOwnedBy(profileId, user.getEmail())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Farmer profile is not owned by this account");
        }
        if (user.getRole() == Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator accounts cannot link marketplace profiles");
        }
        if (user.getProfileId() != null && !user.getProfileId().equals(profileId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A different profile is already linked");
        }
        user.setProfileId(profileId);
        return response(users.save(user));
    }
    private AuthRequests.Token response(AuthUser user) { return new AuthRequests.Token(tokens.create(user),"Bearer",tokens.lifetimeSeconds(),user.getRole().name(),user.getEmail()); }
}
