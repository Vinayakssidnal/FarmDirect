package com.farmdirect.consumer.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.farmdirect.consumer.dto.ConsumerRequest;
import com.farmdirect.consumer.dto.ConsumerResponse;
import com.farmdirect.consumer.service.ConsumerService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/consumers")
@RequiredArgsConstructor
public class ConsumerController {

    private final ConsumerService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ConsumerResponse register(@Valid @RequestBody ConsumerRequest request,
                                     @RequestHeader(value = "X-FarmDirect-User", required = false) String user,
                                     @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                                     @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        if (!"CONSUMER".equals(role) || user == null || !user.equalsIgnoreCase(request.email()) || profileId != null)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Consumer registration must match the signed-in account");
        return service.register(request);
    }

    @GetMapping
    public List<ConsumerResponse> list() {
        return service.list();
    }

    @GetMapping("/{id}")
    public ConsumerResponse get(@PathVariable("id") Long id,
                                @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                                @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        if (!"ADMIN".equals(role) && (!"CONSUMER".equals(role) || profileId == null || !profileId.equals(id)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Consumers may only view their own profile");
        return service.get(id);
    }

    @GetMapping("/{id}/owned-by")
    public boolean ownedBy(@PathVariable("id") Long id, @RequestParam("email") String email) {
        return service.isOwnedBy(id, email);
    }

    @PutMapping("/{id}")
    public ConsumerResponse update(@PathVariable("id") Long id, @Valid @RequestBody ConsumerRequest request,
                                   @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                                   @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId,
                                   @RequestHeader(value = "X-FarmDirect-User", required = false) String user) {
        if (!"ADMIN".equals(role) && (!"CONSUMER".equals(role) || profileId == null || !profileId.equals(id)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Consumers may only update their own profile");
        if (!"ADMIN".equals(role) && (user == null || !user.equalsIgnoreCase(request.email())))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email is managed by the signed-in account");
        return service.update(id, request);
    }
}
