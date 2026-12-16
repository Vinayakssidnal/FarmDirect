package com.farmdirect.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyString;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.UpdateDefinition;
import org.springframework.data.mongodb.core.query.Update;
import com.mongodb.client.result.UpdateResult;
import org.springframework.dao.DuplicateKeyException;

import com.farmdirect.common.exception.BusinessException;
import com.farmdirect.common.exception.ResourceNotFoundException;
import com.farmdirect.common.exception.ServiceUnavailableException;
import com.farmdirect.product.client.FarmerClient;
import com.farmdirect.product.client.FarmerDto;
import com.farmdirect.product.dto.ProductRequest;
import com.farmdirect.product.dto.ProductResponse;
import com.farmdirect.product.model.Product;
import com.farmdirect.product.model.ProductStatus;
import com.farmdirect.product.repository.ProductRepository;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock ProductRepository repository;
    @Mock MongoTemplate mongo;
    @Mock FarmerClient farmerClient;
    @InjectMocks ProductService service;

    private ProductRequest request(Long farmerId) {
        return new ProductRequest(farmerId, "Tomato", "Freshly picked tomatoes.", "vegetables",
                new BigDecimal("40.00"), 100.0,
                LocalDate.now(), null);
    }

    private Product product(double qty, ProductStatus status) {
        Product p = new Product();
        p.setId("p1");
        p.setName("Tomato");
        p.setAvailableQty(qty);
        p.setStatus(status);
        return p;
    }

    @Test
    void farmerEligibilityUsesFeignAndReturnsMinimalEligibleResultWithoutDatabaseAccess() {
        when(farmerClient.getFarmerForEligibility(eq(7L), anyString()))
                .thenReturn(new FarmerDto(7L, "Private Name", null, true, true));

        var result = service.checkFarmerEligibility(7L);

        assertThat(result.farmerId()).isEqualTo(7L);
        assertThat(result.eligible()).isTrue();
        verify(farmerClient).getFarmerForEligibility(eq(7L), anyString());
        verifyNoInteractions(repository, mongo);
    }

    @Test
    void farmerEligibilityIsFalseUnlessFarmerIsBothActiveAndVerified() {
        when(farmerClient.getFarmerForEligibility(eq(7L), anyString()))
                .thenReturn(new FarmerDto(7L, "Private Name", null, false, true));

        var result = service.checkFarmerEligibility(7L);

        assertThat(result.eligible()).isFalse();
        verifyNoInteractions(repository, mongo);
    }

    @Test
    void farmerEligibilityPreservesFarmerNotFoundAndDoesNotTouchProducts() {
        when(farmerClient.getFarmerForEligibility(eq(999L), anyString()))
                .thenThrow(new ResourceNotFoundException("Farmer not found"));

        assertThatThrownBy(() -> service.checkFarmerEligibility(999L))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(repository, mongo);
    }

    @Test
    void farmerEligibilityPreservesDependencyUnavailableAndDoesNotTouchProducts() {
        when(farmerClient.getFarmerForEligibility(eq(7L), anyString()))
                .thenThrow(new ServiceUnavailableException("farmer-service is currently unavailable"));

        assertThatThrownBy(() -> service.checkFarmerEligibility(7L))
                .isInstanceOf(ServiceUnavailableException.class);
        verifyNoInteractions(repository, mongo);
    }

    @Test
    void createRejectsUnverifiedFarmer() {
        when(farmerClient.getFarmer(1L)).thenReturn(new FarmerDto(1L, "Ramu", null, false, true));

        assertThatThrownBy(() -> service.create(request(1L)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("verified");
        verify(repository, never()).save(any());
    }

    @Test
    void createSetsExpiryFromShelfLifeAndNormalisesCategory() {
        when(farmerClient.getFarmer(1L)).thenReturn(new FarmerDto(1L, "Ramu", null, true, true));
        when(repository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));

        ProductResponse response = service.create(request(1L));

        assertThat(response.category()).isEqualTo("VEGETABLES");
        assertThat(response.description()).isEqualTo("Freshly picked tomatoes.");
        assertThat(response.farmerName()).isEqualTo("Ramu");
        assertThat(response.expiryDate()).isEqualTo(LocalDate.now().plusDays(ProductService.DEFAULT_SHELF_LIFE_DAYS));
        assertThat(response.status()).isEqualTo(ProductStatus.AVAILABLE);
    }

    @Test
    void seededProductUsesInsertAndTheSameVerifiedFarmerRulesWithoutTouchingInventory() {
        when(farmerClient.getFarmer(7L)).thenReturn(new FarmerDto(7L, "Meera", "demo-farmer-01", true, true));
        when(repository.insert(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ProductResponse response = service.createSeeded("demo-product-tomatoes",
                new ProductRequest(7L, "Tomatoes", "Sun-ripened tomatoes.", "vegetables",
                        new BigDecimal("38.50"), 42.0, LocalDate.now().minusDays(1), 7));

        assertThat(response.id()).isEqualTo("demo-product-tomatoes");
        assertThat(response.farmerId()).isEqualTo(7L);
        assertThat(response.description()).isEqualTo("Sun-ripened tomatoes.");
        assertThat(response.availableQty()).isEqualTo(42.0);
        assertThat(response.status()).isEqualTo(ProductStatus.AVAILABLE);
        verify(repository).insert(any(Product.class));
        verify(repository, never()).save(any(Product.class));
        verify(mongo, never()).findAndModify(any(Query.class), any(UpdateDefinition.class),
                any(FindAndModifyOptions.class), eq(Product.class));
    }

    @Test
    void seededProductUsesInsertSoAConcurrentExistingRecordCannotBeOverwritten() {
        when(farmerClient.getFarmer(1L)).thenReturn(new FarmerDto(1L, "Ramu", null, true, true));
        when(repository.insert(any(Product.class))).thenThrow(new DuplicateKeyException("duplicate id"));

        assertThatThrownBy(() -> service.createSeeded("demo-product-tomatoes", request(1L)))
                .isInstanceOf(DuplicateKeyException.class);
        verify(repository).insert(any(Product.class));
    }

    @Test
    void reserveDecrementsStock() {
        when(mongo.findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Product.class))).thenReturn(product(60, ProductStatus.AVAILABLE));

        ProductResponse response = service.reserve("p1", 40, "reservation-1");

        assertThat(response.availableQty()).isEqualTo(60);
        assertThat(response.status()).isEqualTo(ProductStatus.AVAILABLE);
    }

    @Test
    void reserveMarksOutOfStockWhenEmptied() {
        when(mongo.findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Product.class))).thenReturn(product(0, ProductStatus.AVAILABLE));

        ProductResponse response = service.reserve("p1", 10, "reservation-1");

        assertThat(response.status()).isEqualTo(ProductStatus.OUT_OF_STOCK);
        verify(mongo).updateFirst(any(Query.class), any(UpdateDefinition.class), eq(Product.class));
    }

    @Test
    void reserveRetryAfterUncertainResponseDoesNotReserveTwice() {
        Product alreadyReserved = product(90, ProductStatus.AVAILABLE);
        alreadyReserved.setReservationIds(List.of("reservation-1"));
        alreadyReserved.setReservationQuantities(Map.of("reservation-1", 10.0));
        when(mongo.findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Product.class))).thenReturn(null);
        when(repository.findById("p1")).thenReturn(Optional.of(alreadyReserved));

        ProductResponse response = service.reserve("p1", 10, "reservation-1");

        assertThat(response.availableQty()).isEqualTo(90);
        verify(mongo).findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Product.class));
    }

    @Test
    void reusingReservationIdForDifferentQuantityIsRejected() {
        Product alreadyReserved = product(90, ProductStatus.AVAILABLE);
        alreadyReserved.setReservationIds(List.of("reservation-1"));
        alreadyReserved.setReservationQuantities(Map.of("reservation-1", 10.0));
        when(mongo.findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Product.class))).thenReturn(null);
        when(repository.findById("p1")).thenReturn(Optional.of(alreadyReserved));

        assertThatThrownBy(() -> service.reserve("p1", 11, "reservation-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("different quantity");
    }

    @Test
    void reserveExplainsInsufficientStock() {
        when(mongo.findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Product.class))).thenReturn(null);
        when(repository.findById("p1")).thenReturn(Optional.of(product(5, ProductStatus.AVAILABLE)));

        assertThatThrownBy(() -> service.reserve("p1", 50, "reservation-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Insufficient stock")
                .hasMessageContaining("available 5.0");
    }

    @Test
    void reserveRejectsExpiredProduct() {
        when(mongo.findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Product.class))).thenReturn(null);
        when(repository.findById("p1")).thenReturn(Optional.of(product(5, ProductStatus.EXPIRED)));

        assertThatThrownBy(() -> service.reserve("p1", 1, "reservation-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void reserveRejectsNonPositiveQuantity() {
        assertThatThrownBy(() -> service.reserve("p1", 0, "reservation-1")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.reserve("p1", -3, "reservation-1")).isInstanceOf(BusinessException.class);
    }

    @Test
    void releaseRestoresAvailabilityForSoldOutProduct() {
        when(mongo.findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Product.class))).thenReturn(product(10, ProductStatus.OUT_OF_STOCK));

        ProductResponse response = service.release("p1", 10, "reservation-1");

        assertThat(response.status()).isEqualTo(ProductStatus.AVAILABLE);
        verify(mongo).updateFirst(any(Query.class), any(UpdateDefinition.class), eq(Product.class));
    }

    @Test
    void releaseRetryAfterUncertainResponseDoesNotRestoreStockTwice() {
        Product alreadyReleased = product(10, ProductStatus.AVAILABLE);
        alreadyReleased.setReservationIds(List.of("reservation-1"));
        alreadyReleased.setReleasedReservationIds(List.of("reservation-1"));
        alreadyReleased.setReservationQuantities(Map.of("reservation-1", 10.0));
        alreadyReleased.setReleaseQuantities(Map.of("reservation-1", 10.0));
        when(mongo.findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Product.class))).thenReturn(null);
        when(repository.findById("p1")).thenReturn(Optional.of(alreadyReleased));

        ProductResponse response = service.release("p1", 10, "reservation-1");

        assertThat(response.availableQty()).isEqualTo(10);
        verify(mongo).findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Product.class));
    }

    @Test
    void legacyCancellationReleaseIsIdempotent() {
        Product released = product(10, ProductStatus.AVAILABLE);
        released.setReleasedReservationIds(List.of("legacy-order-1-2"));
        released.setReleaseQuantities(Map.of("legacy-order-1-2", 10.0));
        when(mongo.findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class),
                eq(Product.class))).thenReturn(null);
        when(repository.findById("p1")).thenReturn(Optional.of(released));

        ProductResponse response = service.releaseLegacy("p1", 10, "legacy-order-1-2");

        assertThat(response.availableQty()).isEqualTo(10);
        verify(mongo).findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class),
                eq(Product.class));
    }

    @Test
    void updateListingChangesMetadataWithoutOverwritingConcurrentStock() {
        Product current = product(42, ProductStatus.AVAILABLE);
        when(repository.findById("p1")).thenReturn(Optional.of(current));
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Product.class)))
                .thenReturn(UpdateResult.acknowledged(1L, 1L, null));

        service.update("p1", new com.farmdirect.product.dto.ProductUpdateRequest(
                "Fresh Tomato", "Updated description", "vegetables", new BigDecimal("45.00"),
                LocalDate.now(), 5));

        org.mockito.ArgumentCaptor<Update> update = org.mockito.ArgumentCaptor.forClass(Update.class);
        verify(mongo).updateFirst(any(Query.class), update.capture(), eq(Product.class));
        assertThat(update.getValue().getUpdateObject().get("$set", org.bson.Document.class))
                .doesNotContainKey("availableQty")
                .containsEntry("description", "Updated description");
    }

    @Test
    void addStockUsesAnAtomicIncrementAndMakesSoldOutListingAvailable() {
        when(mongo.findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class),
                eq(Product.class))).thenReturn(product(12, ProductStatus.AVAILABLE));

        ProductResponse response = service.addStock("p1", 12);

        assertThat(response.availableQty()).isEqualTo(12);
        assertThat(response.status()).isEqualTo(ProductStatus.AVAILABLE);
    }

    @Test
    void archiveMarksListingUnavailableWithoutDeletingIt() {
        when(mongo.findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class),
                eq(Product.class))).thenReturn(product(10, ProductStatus.ARCHIVED));

        service.archive("p1");

        verify(mongo).findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class),
                eq(Product.class));
        verify(repository, never()).deleteById("p1");
    }
}
