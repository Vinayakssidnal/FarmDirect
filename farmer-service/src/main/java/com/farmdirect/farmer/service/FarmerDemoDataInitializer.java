package com.farmdirect.farmer.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import com.farmdirect.farmer.model.Farmer;
import com.farmdirect.farmer.repository.FarmerRepository;

import lombok.RequiredArgsConstructor;

@Component
@ConditionalOnProperty(name = "farmdirect.demo.seed-enabled", havingValue = "true")
@RequiredArgsConstructor
public class FarmerDemoDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(FarmerDemoDataInitializer.class);

    private static final List<FarmerSeed> SEEDS = List.of(
            new FarmerSeed("demo-farmer-01", "Meera Nair", "9000001001", "Haripura", "Mysuru", "ORGANIC",
                    "meera.farmer@demo.example.invalid", true),
            new FarmerSeed("demo-farmer-02", "Anand Rao", "9000001002", "Devanahalli", "Bengaluru Rural", "NATURAL",
                    "anand.farmer@demo.example.invalid", true),
            new FarmerSeed("demo-farmer-03", "Lakshmi Devi", "9000001003", "Sakleshpur", "Hassan", "CONVENTIONAL",
                    "lakshmi.farmer@demo.example.invalid", false));

    private final FarmerRepository farmers;

    @Override
    public void run(ApplicationArguments args) {
        int created = 0;
        int skipped = 0;
        for (FarmerSeed seed : SEEDS) {
            if (farmers.findBySeedKey(seed.seedKey()).isPresent()) {
                skipped++;
                continue;
            }
            if (farmers.existsByPhone(seed.phone())) {
                log.warn("Skipping a demo farmer because its unique phone number is already in use.");
                skipped++;
                continue;
            }

            Farmer farmer = new Farmer();
            farmer.setSeedKey(seed.seedKey());
            farmer.setName(seed.name());
            farmer.setPhone(seed.phone());
            farmer.setVillage(seed.village());
            farmer.setDistrict(seed.district());
            farmer.setFarmType(seed.farmType());
            farmer.setOwnerEmail(seed.ownerEmail());
            farmer.setVerified(seed.verified());
            farmer.setActive(true);
            try {
                farmers.saveAndFlush(farmer);
                created++;
            } catch (DataIntegrityViolationException duplicate) {
                if (farmers.findBySeedKey(seed.seedKey()).isPresent()
                        || farmers.existsByPhone(seed.phone())) {
                    skipped++;
                    continue;
                }
                throw duplicate;
            }
        }
        log.info("Farmer demo-data initialization finished: created={}, skipped={}.", created, skipped);
    }

    private record FarmerSeed(String seedKey, String name, String phone, String village, String district,
                              String farmType, String ownerEmail, boolean verified) {
    }
}
