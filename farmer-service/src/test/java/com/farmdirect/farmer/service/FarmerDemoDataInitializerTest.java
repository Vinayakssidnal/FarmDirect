package com.farmdirect.farmer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.farmdirect.farmer.model.Farmer;
import com.farmdirect.farmer.repository.FarmerRepository;

@ExtendWith(MockitoExtension.class)
class FarmerDemoDataInitializerTest {

    @Mock FarmerRepository farmers;

    @Test
    void seedsThreeProfilesWithTwoVerifiedAndStableOwnershipKeys() throws Exception {
        when(farmers.findBySeedKey(anyString())).thenReturn(Optional.empty());
        when(farmers.existsByPhone(anyString())).thenReturn(false);
        when(farmers.saveAndFlush(any(Farmer.class))).thenAnswer(invocation -> invocation.getArgument(0));

        new FarmerDemoDataInitializer(farmers).run(null);

        ArgumentCaptor<Farmer> saved = ArgumentCaptor.forClass(Farmer.class);
        verify(farmers, times(3)).saveAndFlush(saved.capture());
        List<Farmer> records = saved.getAllValues();
        assertThat(records).hasSize(3);
        assertThat(records).extracting(Farmer::getPhone).doesNotHaveDuplicates()
                .allSatisfy(phone -> assertThat(phone).matches("\\d{10}"));
        assertThat(records).extracting(Farmer::getSeedKey).doesNotHaveDuplicates();
        assertThat(records).filteredOn(Farmer::isVerified).hasSize(2);
        assertThat(records).filteredOn(farmer -> !farmer.isVerified()).hasSize(1);
        assertThat(records).allSatisfy(farmer -> {
            assertThat(farmer.getOwnerEmail()).contains("@demo.example.invalid");
            assertThat(farmer.isActive()).isTrue();
        });
    }

    @Test
    void repeatedStartupSkipsExistingSeedRowsWithoutChangingThem() throws Exception {
        Map<String, Farmer> stored = new HashMap<>();
        when(farmers.findBySeedKey(anyString())).thenAnswer(invocation ->
                Optional.ofNullable(stored.get(invocation.getArgument(0))));
        when(farmers.existsByPhone(anyString())).thenAnswer(invocation ->
                stored.values().stream().anyMatch(farmer -> farmer.getPhone().equals(invocation.getArgument(0))));
        when(farmers.saveAndFlush(any(Farmer.class))).thenAnswer(invocation -> {
            Farmer farmer = invocation.getArgument(0);
            farmer.setId((long) stored.size() + 1);
            stored.put(farmer.getSeedKey(), farmer);
            return farmer;
        });

        FarmerDemoDataInitializer initializer = new FarmerDemoDataInitializer(farmers);
        initializer.run(null);
        Farmer existing = stored.get("demo-farmer-01");
        existing.setName("Developer edited this farmer");
        initializer.run(null);

        assertThat(stored).hasSize(3);
        assertThat(existing.getName()).isEqualTo("Developer edited this farmer");
        verify(farmers, times(3)).saveAndFlush(any(Farmer.class));
    }

    @Test
    void skipsAUserOwnedPhoneCollisionAndPropagatesOtherPersistenceFailures() throws Exception {
        when(farmers.findBySeedKey(anyString())).thenReturn(Optional.empty());
        when(farmers.existsByPhone("9000001001")).thenReturn(true);
        when(farmers.existsByPhone("9000001002")).thenReturn(false);
        when(farmers.saveAndFlush(any(Farmer.class))).thenThrow(new IllegalStateException("database unavailable"));

        assertThatThrownBy(() -> new FarmerDemoDataInitializer(farmers).run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("database unavailable");
        verify(farmers, times(1)).saveAndFlush(any(Farmer.class));
    }
}
