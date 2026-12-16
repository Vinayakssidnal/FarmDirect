package com.farmdirect.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.farmdirect.product.client.FarmerClient;
import com.farmdirect.product.client.FarmerDto;
import com.farmdirect.product.dto.ProductRequest;
import com.farmdirect.product.repository.ProductRepository;

@ExtendWith(MockitoExtension.class)
class ProductDemoDataInitializerTest {

    @Mock ProductRepository products;
    @Mock FarmerClient farmers;
    @Mock ProductService productService;

    @Test
    void seedsNineDescribedProductsOnlyForVerifiedSeedFarmers() throws Exception {
        when(products.existsById(anyString())).thenReturn(false);
        when(farmers.listFarmers()).thenReturn(List.of(
                new FarmerDto(11L, "Meera Nair", "demo-farmer-01", true, true),
                new FarmerDto(12L, "Anand Rao", "demo-farmer-02", true, true),
                new FarmerDto(13L, "Lakshmi Devi", "demo-farmer-03", false, true)));

        new ProductDemoDataInitializer(products, farmers, productService).run(null);

        ArgumentCaptor<String> ids = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<ProductRequest> requests = ArgumentCaptor.forClass(ProductRequest.class);
        verify(productService, times(9)).createSeeded(ids.capture(), requests.capture());
        assertThat(ids.getAllValues()).doesNotHaveDuplicates().allSatisfy(id -> assertThat(id).startsWith("demo-product-"));
        assertThat(requests.getAllValues()).allSatisfy(request -> {
            assertThat(request.description()).isNotBlank();
            assertThat(request.pricePerKg()).isPositive();
            assertThat(request.quantity()).isPositive();
            assertThat(request.harvestDate()).isBeforeOrEqualTo(LocalDate.now());
            assertThat(request.shelfLifeDays()).isPositive();
            assertThat(request.farmerId()).isIn(11L, 12L);
        });
        assertThat(requests.getAllValues()).extracting(ProductRequest::category)
                .contains("VEGETABLES", "FRUITS", "GRAINS");
        assertThat(requests.getAllValues()).extracting(ProductRequest::farmerId)
                .contains(11L, 12L)
                .doesNotContain(13L);
    }

    @Test
    void skipsExistingProductsWithoutCallingTheCreationWorkflow() throws Exception {
        when(products.existsById(anyString())).thenAnswer(invocation ->
                "demo-product-tomatoes".equals(invocation.getArgument(0)));
        when(farmers.listFarmers()).thenReturn(List.of(
                new FarmerDto(11L, "Meera Nair", "demo-farmer-01", true, true),
                new FarmerDto(12L, "Anand Rao", "demo-farmer-02", true, true)));

        new ProductDemoDataInitializer(products, farmers, productService).run(null);

        verify(productService, times(8)).createSeeded(anyString(), any(ProductRequest.class));
    }

    @Test
    void propagatesSeedFailuresSoPartialDataCanBeRetriedWithoutHidingTheCause() throws Exception {
        when(products.existsById(anyString())).thenReturn(false);
        when(farmers.listFarmers()).thenReturn(List.of(
                new FarmerDto(11L, "Meera Nair", "demo-farmer-01", true, true),
                new FarmerDto(12L, "Anand Rao", "demo-farmer-02", true, true)));
        when(productService.createSeeded(anyString(), any(ProductRequest.class)))
                .thenThrow(new IllegalStateException("mongo write failed"));

        assertThatThrownBy(() -> new ProductDemoDataInitializer(products, farmers, productService).run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mongo write failed");
        verify(productService, times(1)).createSeeded(anyString(), any(ProductRequest.class));
        verify(productService, never()).createSeeded(
                org.mockito.ArgumentMatchers.eq("demo-product-spinach"), any(ProductRequest.class));
    }
}
