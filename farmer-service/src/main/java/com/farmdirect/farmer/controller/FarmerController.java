package com.farmdirect.farmer.controller;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.farmdirect.farmer.dto.FarmerRequest;
import com.farmdirect.farmer.dto.FarmerResponse;
import com.farmdirect.farmer.service.FarmerService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/farmers")
@RequiredArgsConstructor
public class FarmerController {

    private static final Logger log = LoggerFactory.getLogger(FarmerController.class);

    private final FarmerService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FarmerResponse register(@Valid @RequestBody FarmerRequest request,
                                   @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                                   @RequestHeader(value = "X-FarmDirect-User", required = false) String user,
                                   @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        if (!"FARMER".equals(role) || user == null || profileId != null)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Farmer registration requires a new signed-in farmer account");
        return service.register(request, user);
    }

    @GetMapping
    public List<FarmerResponse> list(@RequestParam(value = "district", required = false) String district) {
        return service.list(district);
    }

    @GetMapping("/{id}")
    public FarmerResponse get(@PathVariable("id") Long id,
                              @RequestHeader(value = "X-FarmDirect-Diagnostic-Id", required = false) String diagnosticId) {
        if (diagnosticId != null) {
            log.info("Received farmer eligibility diagnostic request diagnosticId={} farmerId={}", diagnosticId, id);
        }
        return service.get(id);
    }

    @GetMapping("/{id}/owned-by")
    public boolean ownedBy(@PathVariable("id") Long id, @RequestParam("email") String email) {
        return service.isOwnedBy(id, email);
    }

    @PutMapping("/{id}")
    public FarmerResponse update(@PathVariable("id") Long id, @Valid @RequestBody FarmerRequest request,
                                 @RequestHeader(value = "X-FarmDirect-Role", required = false) String role,
                                 @RequestHeader(value = "X-FarmDirect-Profile-Id", required = false) Long profileId) {
        if (!"ADMIN".equals(role) && (!"FARMER".equals(role) || profileId == null || !profileId.equals(id))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Farmers may only update their own profile");
        }
        return service.update(id, request);
    }

    @PutMapping("/{id}/verify")
    public FarmerResponse verify(@PathVariable("id") Long id) {
        return service.verify(id);
    }

    /** Called by order-service after an order is delivered. */
    @PutMapping("/{id}/rating")
    public FarmerResponse rate(@PathVariable("id") Long id, @RequestParam("value") double value) {
        return service.rate(id, value);
    }
}
