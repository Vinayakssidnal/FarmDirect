package com.farmdirect.consumer.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.farmdirect.common.exception.BusinessException;
import com.farmdirect.common.exception.ResourceNotFoundException;
import com.farmdirect.consumer.dto.ConsumerRequest;
import com.farmdirect.consumer.dto.ConsumerResponse;
import com.farmdirect.consumer.model.Consumer;
import com.farmdirect.consumer.repository.ConsumerRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ConsumerService {

    private final ConsumerRepository repository;

    @Transactional
    public ConsumerResponse register(ConsumerRequest request) {
        if (repository.existsByEmailIgnoreCase(request.email())) {
            throw new BusinessException("A consumer with this email is already registered");
        }
        Consumer consumer = new Consumer();
        apply(consumer, request);
        return ConsumerResponse.from(repository.save(consumer));
    }

    @Transactional(readOnly = true)
    public ConsumerResponse get(Long id) {
        return ConsumerResponse.from(find(id));
    }

    @Transactional(readOnly = true)
    public boolean isOwnedBy(Long id, String email) {
        return find(id).getEmail().equalsIgnoreCase(email);
    }

    @Transactional(readOnly = true)
    public List<ConsumerResponse> list() {
        return repository.findAll().stream().map(ConsumerResponse::from).toList();
    }

    @Transactional
    public ConsumerResponse update(Long id, ConsumerRequest request) {
        Consumer consumer = find(id);
        apply(consumer, request);
        return ConsumerResponse.from(consumer);
    }

    private void apply(Consumer consumer, ConsumerRequest request) {
        consumer.setName(request.name());
        consumer.setEmail(request.email());
        consumer.setPhone(request.phone());
        consumer.setAddress(request.address());
        consumer.setCity(request.city());
    }

    private Consumer find(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Consumer not found with id " + id));
    }
}
