package com.farmdirect.auth.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import com.farmdirect.auth.dto.AuthRequests;
import com.farmdirect.auth.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RequestHeader;

@RestController @RequestMapping("/auth") @RequiredArgsConstructor
public class AuthController {
    private final AuthService service;
    @PostMapping("/register") @ResponseStatus(HttpStatus.CREATED)
    public AuthRequests.Token register(@Valid @RequestBody AuthRequests.Register request) { return service.register(request); }
    @PostMapping("/login")
    public AuthRequests.Token login(@Valid @RequestBody AuthRequests.Login request) { return service.login(request); }
    @PostMapping("/profile")
    public AuthRequests.Token linkProfile(@RequestHeader("X-FarmDirect-User") String email, @Valid @RequestBody AuthRequests.ProfileLink request) { return service.linkProfile(email, request.profileId()); }
}
