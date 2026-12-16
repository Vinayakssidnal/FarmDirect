package com.farmdirect.consumer.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.farmdirect.consumer.model.Consumer;

public interface ConsumerRepository extends JpaRepository<Consumer, Long> {

    boolean existsByEmailIgnoreCase(String email);

    Optional<Consumer> findByEmailIgnoreCase(String email);

    Optional<Consumer> findBySeedKey(String seedKey);
}
