package com.krit.flashsale.inventory.service;

import com.krit.flashsale.inventory.dto.CreateProductRequest;
import com.krit.flashsale.inventory.dto.ProductResponse;
import com.krit.flashsale.inventory.entity.Product;
import com.krit.flashsale.inventory.exception.ProductAlreadyExistsException;
import com.krit.flashsale.inventory.exception.ProductNotFoundException;
import com.krit.flashsale.inventory.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;

    @Transactional
    public ProductResponse createProduct(CreateProductRequest request) {
        if (productRepository.existsById(request.productCode())) {
            throw new ProductAlreadyExistsException(request.productCode());
        }
        Product product = Product.create(
                request.productCode(),
                request.name(),
                request.price(),
                request.initialStock()
        );
        Product saved = productRepository.save(product);
        log.info("Product {} created with stock {}", saved.getProductCode(), saved.getAvailableQty());
        return ProductResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(String productCode) {
        return productRepository.findById(productCode)
                .map(ProductResponse::from)
                .orElseThrow(() -> new ProductNotFoundException(productCode));
    }

    @Transactional
    public ProductResponse restock(String productCode, int quantity) {
        Product product = productRepository.findById(productCode)
                .orElseThrow(() -> new ProductNotFoundException(productCode));

        product.addStock(quantity);      // just change the object: no save() needed
        productRepository.flush();       // push the UPDATE now so the response shows fresh values

        log.info("Product {} restocked by {}, available now {}",
                productCode, quantity, product.getAvailableQty());
        return ProductResponse.from(product);
    }

    @Transactional(readOnly = true)
    public List<ProductResponse> getAllProducts() {
        return productRepository.findAll(Sort.by("productCode"))
                .stream()
                .map(ProductResponse::from)
                .toList();
    }
}