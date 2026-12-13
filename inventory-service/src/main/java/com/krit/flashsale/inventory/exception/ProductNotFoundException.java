package com.krit.flashsale.inventory.exception;

public class ProductNotFoundException extends RuntimeException {
    public ProductNotFoundException(String productCode) {
        super("Product '" + productCode + "' not found");
    }
}