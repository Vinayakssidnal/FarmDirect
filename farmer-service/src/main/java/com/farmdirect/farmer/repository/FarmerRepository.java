package com.farmdirect.farmer.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.farmdirect.farmer.model.Farmer;

public interface FarmerRepository extends JpaRepository<Farmer, Long> {

    boolean existsByPhone(String phone);

    boolean existsByPhoneAndIdNot(String phone, Long id);

    Optional<Farmer> findBySeedKey(String seedKey);

    List<Farmer> findByDistrictIgnoreCase(String district);
}
