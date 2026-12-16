package com.krit.flashsale.inventory.controller;

import com.krit.flashsale.inventory.dto.ProductResponse;
import com.krit.flashsale.inventory.exception.ProductAlreadyExistsException;
import com.krit.flashsale.inventory.exception.ProductNotFoundException;
import com.krit.flashsale.inventory.service.ProductService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ProductController.class)
class ProductControllerTest {

    private static final String VALID_PRODUCT = """
            {"productCode":"IPHONE-17","name":"iPhone 17","price":79999.00,"initialStock":500}
            """;

    @Autowired MockMvc mockMvc;
    @MockitoBean ProductService productService;

    private ProductResponse iphone(int available) {
        return new ProductResponse("IPHONE-17", "iPhone 17", new BigDecimal("79999.00"), available, 0, null);
    }

    @Test
    @DisplayName("POST product: 201 + Location")
    void createProduct() throws Exception {
        when(productService.createProduct(any())).thenReturn(iphone(500));

        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(VALID_PRODUCT))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/products/IPHONE-17"))
                .andExpect(jsonPath("$.availableQty").value(500));
    }

    @Test
    @DisplayName("POST invalid product: 400 with a message per field")
    void invalidProduct() throws Exception {
        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content("""
                        {"productCode":"iphone 17","name":"","price":0,"initialStock":-1}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.productCode").exists())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.price").exists())
                .andExpect(jsonPath("$.errors.initialStock").exists());

        verifyNoInteractions(productService);
    }

    @Test
    @DisplayName("POST duplicate product: 409")
    void duplicateProduct() throws Exception {
        when(productService.createProduct(any())).thenThrow(new ProductAlreadyExistsException("IPHONE-17"));

        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(VALID_PRODUCT))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Product already exists"));
    }

    @Test
    @DisplayName("GET unknown product: 404")
    void unknownProduct() throws Exception {
        when(productService.getProduct("NOPE")).thenThrow(new ProductNotFoundException("NOPE"));

        mockMvc.perform(get("/api/products/NOPE"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Product not found"));
    }

    @Test
    @DisplayName("POST restock: 200 with new stock")
    void restock() throws Exception {
        when(productService.restock("IPHONE-17", 50)).thenReturn(iphone(550));

        mockMvc.perform(post("/api/products/IPHONE-17/restock")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":50}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQty").value(550));
    }

    @Test
    @DisplayName("POST restock 0: 400")
    void restockZero() throws Exception {
        mockMvc.perform(post("/api/products/IPHONE-17/restock")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.quantity").exists());
    }

    @Test
    @DisplayName("IllegalArgumentException maps to 400")
    void illegalArgumentIs400() throws Exception {
        when(productService.restock(eq("IPHONE-17"), anyInt()))
                .thenThrow(new IllegalArgumentException("Restock quantity must be positive"));

        mockMvc.perform(post("/api/products/IPHONE-17/restock")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid request"));
    }

    @Test
    @DisplayName("IllegalStateException maps to 409")
    void illegalStateIs409() throws Exception {
        when(productService.getProduct("IPHONE-17")).thenThrow(new IllegalStateException("bad state"));

        mockMvc.perform(get("/api/products/IPHONE-17"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Invalid state"));
    }

    @Test
    @DisplayName("DB constraint violation maps to 409")
    void dataIntegrityIs409() throws Exception {
        when(productService.createProduct(any())).thenThrow(new DataIntegrityViolationException("duplicate"));

        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(VALID_PRODUCT))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Data conflict"));
    }

    @Test
    @DisplayName("unexpected error maps to 500 without leaking details")
    void unexpectedIs500() throws Exception {
        when(productService.getProduct("IPHONE-17")).thenThrow(new RuntimeException("NullPointer somewhere"));

        mockMvc.perform(get("/api/products/IPHONE-17"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Something went wrong. Please try again later."));
    }
}