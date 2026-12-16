package com.farmdirect.farmer.service;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.farmdirect.common.exception.BusinessException;
import com.farmdirect.common.exception.ResourceNotFoundException;
import com.farmdirect.farmer.dto.FarmerRequest;
import com.farmdirect.farmer.dto.FarmerResponse;
import com.farmdirect.farmer.model.Farmer;
import com.farmdirect.farmer.repository.FarmerRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class FarmerService {

    private final FarmerRepository repository;

    @Transactional
    public FarmerResponse register(FarmerRequest request, String ownerEmail) {
        if (repository.existsByPhone(request.phone())) {
            throw new BusinessException("A farmer with this phone number is already registered");
        }
        Farmer farmer = new Farmer();
        farmer.setName(request.name());
        farmer.setPhone(request.phone());
        farmer.setVillage(request.village());
        farmer.setDistrict(request.district());
        farmer.setFarmType(request.farmType());
        farmer.setOwnerEmail(ownerEmail.trim().toLowerCase());
        return FarmerResponse.from(repository.save(farmer));
    }

    @Transactional(readOnly = true)
    public boolean isOwnedBy(Long id, String email) {
        String ownerEmail = find(id).getOwnerEmail();
        return ownerEmail != null && ownerEmail.equalsIgnoreCase(email);
    }

    @Transactional(readOnly = true)
    public FarmerResponse get(Long id) {
        return FarmerResponse.from(find(id));
    }

    @Transactional
    public FarmerResponse update(Long id, FarmerRequest request) {
        Farmer farmer = find(id);
        if (repository.existsByPhoneAndIdNot(request.phone(), id)) {
            throw new BusinessException("A farmer with this phone number is already registered");
        }
        farmer.setName(request.name());
        farmer.setPhone(request.phone());
        farmer.setVillage(request.village());
        farmer.setDistrict(request.district());
        farmer.setFarmType(request.farmType());
        return FarmerResponse.from(repository.save(farmer));
    }

    @Transactional(readOnly = true)
    public List<FarmerResponse> list(String district) {
        List<Farmer> farmers = (district == null || district.isBlank())
                ? repository.findAll()
                : repository.findByDistrictIgnoreCase(district);
        return farmers.stream().map(FarmerResponse::from).toList();
    }

    @Transactional
    public FarmerResponse verify(Long id) {
        Farmer farmer = find(id);
        farmer.setVerified(true);
        return FarmerResponse.from(farmer);
    }

    /** Adds one rating (1-5) and keeps a running average. */
    @Transactional
    public FarmerResponse rate(Long id, double value) {
        if (value < 1 || value > 5) {
            throw new BusinessException("Rating must be between 1 and 5", HttpStatus.BAD_REQUEST);
        }
        Farmer farmer = find(id);
        int count = farmer.getRatingCount();
        double average = ((farmer.getRating() * count) + value) / (count + 1);
        farmer.setRating(Math.round(average * 100.0) / 100.0);
        farmer.setRatingCount(count + 1);
        return FarmerResponse.from(farmer);
    }

    private Farmer find(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer not found with id " + id));
    }
}
