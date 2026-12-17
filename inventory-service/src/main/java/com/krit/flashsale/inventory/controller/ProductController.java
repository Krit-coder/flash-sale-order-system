package com.krit.flashsale.inventory.controller;

import com.krit.flashsale.inventory.dto.CreateProductRequest;
import com.krit.flashsale.inventory.dto.ProductResponse;
import com.krit.flashsale.inventory.dto.RestockRequest;
import com.krit.flashsale.inventory.service.ProductService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    @PostMapping
    public ResponseEntity<ProductResponse> createProduct(@Valid @RequestBody CreateProductRequest request) {
        ProductResponse product = productService.createProduct(request);
        return ResponseEntity
                .created(URI.create("/api/products/" + product.productCode()))   // 201
                .body(product);
    }

    @GetMapping("/{productCode}")
    public ProductResponse getProduct(@PathVariable String productCode) {
        return productService.getProduct(productCode);
    }

    @PostMapping("/{productCode}/restock")
    public ProductResponse restock(@PathVariable String productCode,
                                   @Valid @RequestBody RestockRequest request) {
        return productService.restock(productCode, request.quantity());
    }

    @GetMapping
    public List<ProductResponse> getAllProducts() {
        return productService.getAllProducts();
    }
}