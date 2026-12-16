package com.farmdirect.product.repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.mongodb.repository.MongoRepository;

import com.farmdirect.product.model.Product;
import com.farmdirect.product.model.ProductStatus;

public interface ProductRepository extends MongoRepository<Product, String> {

    List<Product> findByStatus(ProductStatus status);

    List<Product> findByStatusAndCategoryIgnoreCase(ProductStatus status, String category);

    List<Product> findByFarmerId(Long farmerId);

    List<Product> findByStatusNotAndExpiryDateBefore(ProductStatus status, LocalDate date);
}
