package com.farmdirect.product.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import com.farmdirect.product.dto.FarmerEligibilityResponse;
import com.farmdirect.product.service.ProductService;

@ExtendWith(MockitoExtension.class)
class ProductControllerTest {
    @Mock ProductService service;
    @InjectMocks ProductController controller;

    @Test
    void diagnosticReturnsMinimalEligibilityForAdmin() {
        when(service.checkFarmerEligibility(7L)).thenReturn(new FarmerEligibilityResponse(7L, true));

        FarmerEligibilityResponse response = controller.farmerEligibility(7L, "ADMIN");

        assertThat(response).isEqualTo(new FarmerEligibilityResponse(7L, true));
        verify(service).checkFarmerEligibility(7L);
    }

    @Test
    void diagnosticRejectsNonAdminBeforeCallingService() {
        assertThatThrownBy(() -> controller.farmerEligibility(7L, "FARMER"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Administrator access is required");
        verifyNoInteractions(service);
    }
}
