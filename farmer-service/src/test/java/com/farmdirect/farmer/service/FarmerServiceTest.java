package com.farmdirect.farmer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.farmdirect.common.exception.BusinessException;
import com.farmdirect.farmer.dto.FarmerRequest;
import com.farmdirect.farmer.model.Farmer;
import com.farmdirect.farmer.repository.FarmerRepository;

@ExtendWith(MockitoExtension.class)
class FarmerServiceTest {

    @Mock FarmerRepository repository;
    @InjectMocks FarmerService service;

    @Test
    void registersAndReturnsUnverifiedFarmer() {
        when(repository.existsByPhone("5551234567")).thenReturn(false);
        when(repository.save(any(Farmer.class))).thenAnswer(invocation -> {
            Farmer saved = invocation.getArgument(0);
            saved.setId(7L);
            return saved;
        });

        var response = service.register(new FarmerRequest("Ravi", "5551234567", "Haliyal", "Uttara Kannada", "Organic"),
                "Ravi@Example.Test");

        assertThat(response.id()).isEqualTo(7L);
        assertThat(response.verified()).isFalse();
        ArgumentCaptor<Farmer> saved = ArgumentCaptor.forClass(Farmer.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getOwnerEmail()).isEqualTo("ravi@example.test");
    }

    @Test
    void rejectsDuplicatePhoneOnProfileUpdate() {
        Farmer farmer = new Farmer();
        farmer.setId(7L);
        when(repository.findById(7L)).thenReturn(Optional.of(farmer));
        when(repository.existsByPhoneAndIdNot("5550000000", 7L)).thenReturn(true);

        assertThatThrownBy(() -> service.update(7L,
                new FarmerRequest("Ravi", "5550000000", "Haliyal", "Uttara Kannada", "Organic")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already registered");
        verify(repository, never()).save(any(Farmer.class));
    }

    @Test
    void verifiesFarmer() {
        Farmer farmer = new Farmer();
        farmer.setId(7L);
        when(repository.findById(7L)).thenReturn(Optional.of(farmer));

        var response = service.verify(7L);

        assertThat(response.verified()).isTrue();
    }
}
