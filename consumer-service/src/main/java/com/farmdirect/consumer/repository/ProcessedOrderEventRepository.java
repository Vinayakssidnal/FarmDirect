package com.farmdirect.consumer.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import com.farmdirect.consumer.model.ProcessedOrderEvent;

public interface ProcessedOrderEventRepository extends JpaRepository<ProcessedOrderEvent, String> {
    List<ProcessedOrderEvent> findByConsumerIdOrderByOccurredAtDesc(Long consumerId);
}
