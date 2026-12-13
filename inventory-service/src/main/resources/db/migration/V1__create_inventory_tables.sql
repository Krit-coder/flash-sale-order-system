CREATE TABLE products (
                          product_code   VARCHAR(30)   NOT NULL,
                          name           VARCHAR(100)  NOT NULL,
                          price          DECIMAL(10,2) NOT NULL,
                          available_qty  INT           NOT NULL,
                          reserved_qty   INT           NOT NULL DEFAULT 0,
                          version        INT           NOT NULL DEFAULT 0,
                          created_at     DATETIME(6)   NOT NULL,
                          updated_at     DATETIME(6)   NOT NULL,

                          PRIMARY KEY (product_code),
                          CONSTRAINT chk_products_available_non_negative CHECK (available_qty >= 0),
                          CONSTRAINT chk_products_reserved_non_negative  CHECK (reserved_qty >= 0),
                          CONSTRAINT chk_products_price_positive         CHECK (price > 0)
);

CREATE TABLE stock_reservations (
                                    id            BIGINT       NOT NULL AUTO_INCREMENT,
                                    order_id      BIGINT       NOT NULL,
                                    product_code  VARCHAR(30)  NOT NULL,
                                    quantity      INT          NOT NULL,
                                    status        VARCHAR(20)  NOT NULL,
                                    created_at    DATETIME(6)  NOT NULL,
                                    updated_at    DATETIME(6)  NOT NULL,

                                    PRIMARY KEY (id),
                                    CONSTRAINT uk_reservations_order_id UNIQUE (order_id),
                                    CONSTRAINT fk_reservations_product  FOREIGN KEY (product_code) REFERENCES products (product_code),
                                    CONSTRAINT chk_reservations_quantity_positive CHECK (quantity > 0),
                                    INDEX idx_reservations_status (status)
);