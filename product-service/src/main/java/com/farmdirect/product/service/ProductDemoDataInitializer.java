package com.farmdirect.product.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import com.farmdirect.product.client.FarmerClient;
import com.farmdirect.product.client.FarmerDto;
import com.farmdirect.product.dto.ProductRequest;
import com.farmdirect.product.repository.ProductRepository;

import lombok.RequiredArgsConstructor;

@Component
@ConditionalOnProperty(name = "farmdirect.demo.seed-enabled", havingValue = "true")
@RequiredArgsConstructor
public class ProductDemoDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ProductDemoDataInitializer.class);

    private static final List<ProductSeed> SEEDS = List.of(
            new ProductSeed("demo-product-tomatoes", "demo-farmer-01", "Vine-ripened tomatoes",
                    "Firm, sun-ripened tomatoes harvested from a small organic plot.", "VEGETABLES", "38.50", 42, 7),
            new ProductSeed("demo-product-spinach", "demo-farmer-01", "Fresh spinach",
                    "Tender leafy spinach, washed and bundled after harvest.", "VEGETABLES", "32.00", 18, 5),
            new ProductSeed("demo-product-ragi", "demo-farmer-01", "Ragi millet",
                    "Naturally dried whole ragi grains from the latest harvest.", "GRAINS", "65.00", 30, 60),
            new ProductSeed("demo-product-red-rice", "demo-farmer-01", "Hand-pounded red rice",
                    "Nutty, minimally milled red rice grown without intensive processing.", "GRAINS", "78.00", 35, 60),
            new ProductSeed("demo-product-mangoes", "demo-farmer-02", "Alphonso mangoes",
                    "Naturally ripened, fragrant mangoes selected at peak sweetness.", "FRUITS", "120.00", 25, 10),
            new ProductSeed("demo-product-bananas", "demo-farmer-02", "Nendran bananas",
                    "Locally grown Nendran bananas, harvested in small fresh batches.", "FRUITS", "48.00", 40, 8),
            new ProductSeed("demo-product-sweet-corn", "demo-farmer-02", "Sweet corn",
                    "Freshly picked sweet corn with crisp kernels, ready for the table.", "VEGETABLES", "36.00", 22, 5),
            new ProductSeed("demo-product-pumpkin", "demo-farmer-02", "Country pumpkin",
                    "Mature, firm pumpkin grown in open fields and sold by weight.", "VEGETABLES", "30.00", 28, 14),
            new ProductSeed("demo-product-green-gram", "demo-farmer-01", "Green gram",
                    "Clean, locally grown whole green gram suitable for everyday cooking.", "GRAINS", "92.00", 24, 60));

    private final ProductRepository products;
    private final FarmerClient farmers;
    private final ProductService productService;

    @Override
    public void run(ApplicationArguments args) {
        Map<String, FarmerDto> farmersBySeedKey = farmers.listFarmers().stream()
                .filter(farmer -> farmer.seedKey() != null)
                .collect(Collectors.toMap(FarmerDto::seedKey, Function.identity(), (first, ignored) -> first));

        int created = 0;
        int skipped = 0;
        for (ProductSeed seed : SEEDS) {
            if (products.existsById(seed.id())) {
                skipped++;
                continue;
            }

            FarmerDto farmer = farmersBySeedKey.get(seed.farmerSeedKey());
            if (farmer == null || !farmer.active() || !farmer.verified()) {
                log.warn("Skipping demo products because their seeded farmer is missing, inactive, or unverified.");
                skipped++;
                continue;
            }

            ProductRequest request = new ProductRequest(farmer.id(), seed.name(), seed.description(), seed.category(),
                    new BigDecimal(seed.price()), (double) seed.quantity(), LocalDate.now().minusDays(1),
                    seed.shelfLifeDays());
            try {
                productService.createSeeded(seed.id(), request);
                created++;
            } catch (DuplicateKeyException duplicate) {
                if (products.existsById(seed.id())) {
                    skipped++;
                    continue;
                }
                throw duplicate;
            }
        }
        log.info("Product demo-data initialization finished: created={}, skipped={}.", created, skipped);
    }

    private record ProductSeed(String id, String farmerSeedKey, String name, String description, String category,
                               String price, int quantity, int shelfLifeDays) {
    }
}
