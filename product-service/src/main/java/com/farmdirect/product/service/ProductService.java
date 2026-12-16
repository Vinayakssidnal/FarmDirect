package com.farmdirect.product.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.farmdirect.common.exception.BusinessException;
import com.farmdirect.common.exception.ResourceNotFoundException;
import com.farmdirect.product.client.FarmerClient;
import com.farmdirect.product.client.FarmerDto;
import com.farmdirect.product.dto.ProductRequest;
import com.farmdirect.product.dto.ProductResponse;
import com.farmdirect.product.dto.ProductUpdateRequest;
import com.farmdirect.product.dto.FarmerEligibilityResponse;
import com.farmdirect.product.model.Product;
import com.farmdirect.product.model.ProductStatus;
import com.farmdirect.product.repository.ProductRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductService.class);
    static final int DEFAULT_SHELF_LIFE_DAYS = 5;
    /** Below this many kg a product counts as sold out (guards against floating point leftovers). */
    static final double EMPTY_THRESHOLD = 0.001;

    private final ProductRepository repository;
    private final MongoTemplate mongo;
    private final FarmerClient farmerClient;

    public ProductResponse create(ProductRequest request) {
        return create(request, null);
    }

    ProductResponse createSeeded(String id, ProductRequest request) {
        return create(request, id);
    }

    private ProductResponse create(ProductRequest request, String id) {
        FarmerDto farmer = farmerClient.getFarmer(request.farmerId());
        log.info("Validated farmer-service response for product listing: farmerId={}", farmer.id());
        if (!farmer.active()) {
            throw new BusinessException("Farmer " + farmer.id() + " is not active");
        }
        if (!farmer.verified()) {
            throw new BusinessException("Only verified farmers can list produce. Farmer " + farmer.id()
                    + " is not verified yet");
        }

        int shelfLife = request.shelfLifeDays() == null ? DEFAULT_SHELF_LIFE_DAYS : request.shelfLifeDays();
        LocalDate expiry = request.harvestDate().plusDays(shelfLife);
        if (expiry.isBefore(LocalDate.now())) {
            throw new BusinessException("This produce is already past its shelf life", HttpStatus.BAD_REQUEST);
        }

        Product product = new Product();
        product.setId(id);
        product.setFarmerId(farmer.id());
        product.setFarmerName(farmer.name());
        product.setName(request.name().trim());
        product.setDescription(request.description() == null ? null : request.description().trim());
        product.setCategory(request.category().trim().toUpperCase());
        product.setPricePerKg(request.pricePerKg());
        product.setAvailableQty(request.quantity());
        product.setHarvestDate(request.harvestDate());
        product.setExpiryDate(expiry);
        product.setStatus(ProductStatus.AVAILABLE);
        product.setCreatedAt(LocalDateTime.now());
        return ProductResponse.from(id == null ? repository.save(product) : repository.insert(product));
    }

    public ProductResponse get(String id) {
        return ProductResponse.from(find(id));
    }

    public FarmerEligibilityResponse checkFarmerEligibility(Long farmerId) {
        String diagnosticId = UUID.randomUUID().toString();
        log.info("Starting farmer eligibility Feign check diagnosticId={} farmerId={}", diagnosticId, farmerId);
        FarmerDto farmer = farmerClient.getFarmerForEligibility(farmerId, diagnosticId);
        boolean eligible = farmer.active() && farmer.verified();
        log.info("Completed farmer eligibility Feign check diagnosticId={} farmerId={} eligible={}",
                diagnosticId, farmer.id(), eligible);
        return new FarmerEligibilityResponse(farmer.id(), eligible);
    }

    public ProductResponse update(String id, ProductUpdateRequest request) {
        Product current = find(id);
        if (current.getStatus() == ProductStatus.ARCHIVED || current.getStatus() == ProductStatus.EXPIRED) {
            throw new BusinessException("Archived or expired listings cannot be edited");
        }

        int shelfLife = request.shelfLifeDays() == null ? DEFAULT_SHELF_LIFE_DAYS : request.shelfLifeDays();
        LocalDate expiry = request.harvestDate().plusDays(shelfLife);
        if (expiry.isBefore(LocalDate.now())) {
            throw new BusinessException("This produce is already past its shelf life", HttpStatus.BAD_REQUEST);
        }

        Query query = new Query(Criteria.where("id").is(id)
                .and("status").in(ProductStatus.AVAILABLE, ProductStatus.OUT_OF_STOCK));
        Update update = new Update()
                .set("name", request.name().trim())
                .set("category", request.category().trim().toUpperCase())
                .set("pricePerKg", request.pricePerKg())
                .set("harvestDate", request.harvestDate())
                .set("expiryDate", expiry);
        if (request.description() != null) {
            update.set("description", request.description().trim());
        }
        var result = mongo.updateFirst(query, update, Product.class);
        if (result.getMatchedCount() == 0) {
            throw new BusinessException("This listing is no longer editable");
        }
        return get(id);
    }

    public ProductResponse addStock(String id, double quantity) {
        requirePositive(quantity);
        Query query = new Query(Criteria.where("id").is(id)
                .and("status").in(ProductStatus.AVAILABLE, ProductStatus.OUT_OF_STOCK)
                .and("expiryDate").gte(LocalDate.now()));
        Product updated = mongo.findAndModify(query,
                new Update().inc("availableQty", quantity).set("status", ProductStatus.AVAILABLE),
                FindAndModifyOptions.options().returnNew(true), Product.class);
        if (updated == null) {
            Product current = find(id);
            throw new BusinessException("Stock cannot be added to a " + current.getStatus().name().toLowerCase() + " listing");
        }
        return ProductResponse.from(updated);
    }

    public void archive(String id) {
        Product archived = mongo.findAndModify(new Query(Criteria.where("id").is(id)),
                new Update().set("status", ProductStatus.ARCHIVED),
                FindAndModifyOptions.options().returnNew(true), Product.class);
        if (archived == null) {
            throw new ResourceNotFoundException("Product not found with id " + id);
        }
    }

    /** Without filters only buyable (AVAILABLE) produce is returned. */
    public List<ProductResponse> list(String category, Long farmerId) {
        List<Product> products;
        if (farmerId != null) {
            products = repository.findByFarmerId(farmerId);
            if (category != null && !category.isBlank()) {
                products = products.stream().filter(p -> p.getCategory().equalsIgnoreCase(category)).toList();
            }
        } else if (category != null && !category.isBlank()) {
            products = repository.findByStatusAndCategoryIgnoreCase(ProductStatus.AVAILABLE, category);
        } else {
            products = repository.findByStatus(ProductStatus.AVAILABLE);
        }
        return products.stream().map(ProductResponse::from).toList();
    }

    /**
     * Atomically takes {@code quantity} kg out of stock. The stock check and the decrement happen in a single
     * MongoDB findAndModify, so two buyers can never reserve the same kilograms.
     */
    public ProductResponse reserve(String id, double quantity, String reservationId) {
        requirePositive(quantity);
        requireReservationId(reservationId);

        Query query = new Query(Criteria.where("id").is(id)
                .and("status").is(ProductStatus.AVAILABLE)
                .and("availableQty").gte(quantity)
                .and("reservationIds").ne(reservationId)
                .and("releasedReservationIds").ne(reservationId));
        Product updated = mongo.findAndModify(query,
                new Update().inc("availableQty", -quantity).addToSet("reservationIds", reservationId)
                        .set("reservationQuantities." + reservationId, quantity),
                FindAndModifyOptions.options().returnNew(true), Product.class);

        if (updated == null) {
            Product current = find(id);
            if (contains(current.getReleasedReservationIds(), reservationId)) {
                throw new BusinessException("Reservation has already been released", HttpStatus.CONFLICT);
            }
            if (contains(current.getReservationIds(), reservationId)) {
                if (!sameQuantity(current.getReservationQuantities(), reservationId, quantity)) {
                    throw new BusinessException("Reservation ID was already used for a different quantity",
                            HttpStatus.CONFLICT);
                }
                return ProductResponse.from(current);
            }
            if (current.getStatus() == ProductStatus.EXPIRED) {
                throw new BusinessException("'" + current.getName() + "' has expired and cannot be ordered");
            }
            throw new BusinessException("Insufficient stock for '" + current.getName() + "': requested "
                    + quantity + " kg, available " + current.getAvailableQty() + " kg");
        }

        if (updated.getAvailableQty() < EMPTY_THRESHOLD) {
            mongo.updateFirst(new Query(Criteria.where("id").is(id).and("availableQty").lt(EMPTY_THRESHOLD)),
                    new Update().set("status", ProductStatus.OUT_OF_STOCK), Product.class);
            updated.setStatus(ProductStatus.OUT_OF_STOCK);
        }
        return ProductResponse.from(updated);
    }

    /** Puts stock back (order cancelled or order creation rolled back). */
    public ProductResponse release(String id, double quantity, String reservationId) {
        requirePositive(quantity);
        requireReservationId(reservationId);

        Query release = new Query(Criteria.where("id").is(id)
                .and("reservationIds").is(reservationId)
                .and("reservationQuantities." + reservationId).is(quantity)
                .and("releasedReservationIds").ne(reservationId));
        Product updated = mongo.findAndModify(release,
                releaseStockUpdate(quantity, reservationId),
                FindAndModifyOptions.options().returnNew(true), Product.class);
        if (updated == null) {
            Product current = find(id);
            if (contains(current.getReleasedReservationIds(), reservationId)) {
                if (!sameQuantity(current.getReleaseQuantities(), reservationId, quantity)) {
                    throw new BusinessException("Reservation release ID was already used for a different quantity",
                            HttpStatus.CONFLICT);
                }
                return ProductResponse.from(current);
            }
            if (contains(current.getReservationIds(), reservationId)) {
                if (!sameQuantity(current.getReservationQuantities(), reservationId, quantity)) {
                    throw new BusinessException("Release quantity does not match reservation", HttpStatus.CONFLICT);
                }
                updated = releaseOnce(release, id, quantity, reservationId);
                if (updated == null) {
                    return completedReleaseOrFail(id, reservationId, quantity);
                }
            } else {
                Product tombstone = mongo.findAndModify(new Query(Criteria.where("id").is(id)
                                .and("reservationIds").ne(reservationId)
                                .and("releasedReservationIds").ne(reservationId)),
                        new Update().addToSet("releasedReservationIds", reservationId)
                                .set("releaseQuantities." + reservationId, quantity),
                        FindAndModifyOptions.options().returnNew(true), Product.class);
                if (tombstone != null) {
                    return ProductResponse.from(tombstone);
                }
                current = find(id);
                if (contains(current.getReleasedReservationIds(), reservationId)) {
                    if (!sameQuantity(current.getReleaseQuantities(), reservationId, quantity)) {
                        throw new BusinessException("Reservation release ID was already used for a different quantity",
                                HttpStatus.CONFLICT);
                    }
                    return ProductResponse.from(current);
                }
                if (!contains(current.getReservationIds(), reservationId)) {
                    throw new BusinessException("Reservation does not exist for this product", HttpStatus.CONFLICT);
                }
                if (!sameQuantity(current.getReservationQuantities(), reservationId, quantity)) {
                    throw new BusinessException("Release quantity does not match reservation", HttpStatus.CONFLICT);
                }
                updated = releaseOnce(release, id, quantity, reservationId);
                if (updated == null) {
                    return completedReleaseOrFail(id, reservationId, quantity);
                }
            }
        }

        return refreshAvailability(id, updated);
    }

    /** Returns inventory from orders created before reservation IDs were stored on order items. */
    public ProductResponse releaseLegacy(String id, double quantity, String releaseId) {
        requirePositive(quantity);
        requireReservationId(releaseId);
        Query release = new Query(Criteria.where("id").is(id).and("releasedReservationIds").ne(releaseId));
        Product updated = mongo.findAndModify(release, releaseStockUpdate(quantity, releaseId),
                FindAndModifyOptions.options().returnNew(true), Product.class);
        if (updated == null) {
            Product current = find(id);
            if (!contains(current.getReleasedReservationIds(), releaseId)
                    || !sameQuantity(current.getReleaseQuantities(), releaseId, quantity)) {
                throw new BusinessException("Legacy release state changed; retry with the same request",
                        HttpStatus.CONFLICT);
            }
            return ProductResponse.from(current);
        }
        return refreshAvailability(id, updated);
    }

    /** Marks produce past its expiry date as EXPIRED. Returns how many products were changed. */
    public int expireStaleProducts() {
        List<Product> stale = repository.findByStatusNotAndExpiryDateBefore(ProductStatus.EXPIRED, LocalDate.now());
        stale.forEach(p -> p.setStatus(ProductStatus.EXPIRED));
        repository.saveAll(stale);
        return stale.size();
    }

    private Product find(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id " + id));
    }

    private void requirePositive(double quantity) {
        if (!(quantity > 0)) {
            throw new BusinessException("Quantity must be greater than zero", HttpStatus.BAD_REQUEST);
        }
    }

    private void requireReservationId(String reservationId) {
        if (reservationId == null || reservationId.isBlank() || reservationId.length() > 100) {
            throw new BusinessException("A valid reservationId is required", HttpStatus.BAD_REQUEST);
        }
    }

    private boolean contains(List<String> values, String value) {
        return values != null && values.contains(value);
    }

    private boolean sameQuantity(java.util.Map<String, Double> quantities, String id, double quantity) {
        return quantities != null && quantities.containsKey(id)
                && Double.compare(quantities.get(id), quantity) == 0;
    }

    private Update releaseStockUpdate(double quantity, String reservationId) {
        return new Update().inc("availableQty", quantity).addToSet("releasedReservationIds", reservationId)
                .set("releaseQuantities." + reservationId, quantity);
    }

    private Product releaseOnce(Query query, String id, double quantity, String reservationId) {
        return mongo.findAndModify(query, releaseStockUpdate(quantity, reservationId),
                FindAndModifyOptions.options().returnNew(true), Product.class);
    }

    private ProductResponse completedReleaseOrFail(String id, String reservationId, double quantity) {
        Product current = find(id);
        if (contains(current.getReleasedReservationIds(), reservationId)
                && sameQuantity(current.getReleaseQuantities(), reservationId, quantity)) {
            return ProductResponse.from(current);
        }
        throw new BusinessException("Reservation release state changed; retry with the same request",
                HttpStatus.CONFLICT);
    }

    private ProductResponse refreshAvailability(String id, Product updated) {
        if (updated.getStatus() == ProductStatus.OUT_OF_STOCK && updated.getAvailableQty() >= EMPTY_THRESHOLD) {
            mongo.updateFirst(new Query(Criteria.where("id").is(id).and("status").is(ProductStatus.OUT_OF_STOCK)),
                    new Update().set("status", ProductStatus.AVAILABLE), Product.class);
            updated.setStatus(ProductStatus.AVAILABLE);
        }
        return ProductResponse.from(updated);
    }
}
