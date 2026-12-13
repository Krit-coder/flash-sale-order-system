package com.krit.flashsale.inventory.repository;

import com.krit.flashsale.inventory.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<Product, String> {
}