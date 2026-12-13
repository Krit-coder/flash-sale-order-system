package com.krit.flashsale.inventory.exception;

public class ProductAlreadyExistsException extends RuntimeException {
    public ProductAlreadyExistsException(String productCode) {
        super("Product '" + productCode + "' already exists");
    }
}