package com.farmdirect.consumer.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import com.farmdirect.consumer.model.Consumer;
import com.farmdirect.consumer.repository.ConsumerRepository;

import lombok.RequiredArgsConstructor;

@Component
@ConditionalOnProperty(name = "farmdirect.demo.seed-enabled", havingValue = "true")
@RequiredArgsConstructor
public class ConsumerDemoDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ConsumerDemoDataInitializer.class);

    private static final List<ConsumerSeed> SEEDS = List.of(
            new ConsumerSeed("demo-consumer-01", "Asha Menon", "asha.consumer@demo.example.invalid",
                    "9000002001", "12 Market Lane", "Mysuru"),
            new ConsumerSeed("demo-consumer-02", "Kiran Shah", "kiran.consumer@demo.example.invalid",
                    "9000002002", "8 Lake View Road", "Bengaluru"),
            new ConsumerSeed("demo-consumer-03", "Nisha Kumar", "nisha.consumer@demo.example.invalid",
                    "9000002003", "41 Orchard Street", "Hassan"));

    private final ConsumerRepository consumers;

    @Override
    public void run(ApplicationArguments args) {
        int created = 0;
        int skipped = 0;
        for (ConsumerSeed seed : SEEDS) {
            if (consumers.findBySeedKey(seed.seedKey()).isPresent()) {
                skipped++;
                continue;
            }
            if (consumers.existsByEmailIgnoreCase(seed.email())) {
                log.warn("Skipping a demo consumer because its unique email address is already in use.");
                skipped++;
                continue;
            }

            Consumer consumer = new Consumer();
            consumer.setSeedKey(seed.seedKey());
            consumer.setName(seed.name());
            consumer.setEmail(seed.email());
            consumer.setPhone(seed.phone());
            consumer.setAddress(seed.address());
            consumer.setCity(seed.city());
            try {
                consumers.saveAndFlush(consumer);
                created++;
            } catch (DataIntegrityViolationException duplicate) {
                if (consumers.findBySeedKey(seed.seedKey()).isPresent()
                        || consumers.existsByEmailIgnoreCase(seed.email())) {
                    skipped++;
                    continue;
                }
                throw duplicate;
            }
        }
        log.info("Consumer demo-data initialization finished: created={}, skipped={}.", created, skipped);
    }

    private record ConsumerSeed(String seedKey, String name, String email, String phone, String address, String city) {
    }
}
