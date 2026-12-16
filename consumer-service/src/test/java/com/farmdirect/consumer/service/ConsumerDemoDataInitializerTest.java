package com.farmdirect.consumer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.farmdirect.consumer.model.Consumer;
import com.farmdirect.consumer.repository.ConsumerRepository;

@ExtendWith(MockitoExtension.class)
class ConsumerDemoDataInitializerTest {

    @Mock ConsumerRepository consumers;

    @Test
    void seedsThreeUniqueConsumerProfilesAndPreservesThemOnRestart() throws Exception {
        Map<String, Consumer> stored = new HashMap<>();
        when(consumers.findBySeedKey(anyString())).thenAnswer(invocation ->
                Optional.ofNullable(stored.get(invocation.getArgument(0))));
        when(consumers.existsByEmailIgnoreCase(anyString())).thenAnswer(invocation ->
                stored.values().stream().anyMatch(consumer ->
                        consumer.getEmail().equalsIgnoreCase(invocation.getArgument(0))));
        when(consumers.saveAndFlush(any(Consumer.class))).thenAnswer(invocation -> {
            Consumer consumer = invocation.getArgument(0);
            consumer.setId((long) stored.size() + 1);
            stored.put(consumer.getSeedKey(), consumer);
            return consumer;
        });

        ConsumerDemoDataInitializer initializer = new ConsumerDemoDataInitializer(consumers);
        initializer.run(null);
        Consumer existing = stored.get("demo-consumer-01");
        existing.setName("Developer edited this consumer");
        initializer.run(null);

        assertThat(stored).hasSize(3);
        assertThat(stored.values()).extracting(Consumer::getEmail).doesNotHaveDuplicates()
                .allSatisfy(email -> assertThat(email).contains("@demo.example.invalid"));
        assertThat(stored.values()).extracting(Consumer::getSeedKey).doesNotHaveDuplicates();
        assertThat(existing.getName()).isEqualTo("Developer edited this consumer");
        verify(consumers, times(3)).saveAndFlush(any(Consumer.class));
    }

    @Test
    void doesNotOverwriteAnExistingEmailAndPropagatesUnrelatedFailures() throws Exception {
        when(consumers.findBySeedKey(anyString())).thenReturn(Optional.empty());
        when(consumers.existsByEmailIgnoreCase("asha.consumer@demo.example.invalid")).thenReturn(true);
        when(consumers.existsByEmailIgnoreCase("kiran.consumer@demo.example.invalid")).thenReturn(false);
        when(consumers.saveAndFlush(any(Consumer.class))).thenThrow(new IllegalStateException("database unavailable"));

        assertThatThrownBy(() -> new ConsumerDemoDataInitializer(consumers).run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("database unavailable");
        verify(consumers, times(1)).saveAndFlush(any(Consumer.class));
    }
}
