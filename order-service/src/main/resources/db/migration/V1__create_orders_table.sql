CREATE TABLE orders (
                        id               BIGINT        NOT NULL AUTO_INCREMENT,
                        order_number     VARCHAR(30)   NOT NULL,
                        user_id          BIGINT        NOT NULL,
                        product_code     VARCHAR(30)   NOT NULL,
                        quantity         INT           NOT NULL,
                        unit_price       DECIMAL(10,2) NULL,      -- filled when inventory reserves stock
                        total_amount     DECIMAL(12,2) NULL,
                        status           VARCHAR(20)   NOT NULL,
                        failure_reason   VARCHAR(100)  NULL,
                        idempotency_key  VARCHAR(64)   NOT NULL,
                        version          INT           NOT NULL DEFAULT 0,
                        created_at       DATETIME(6)   NOT NULL,
                        updated_at       DATETIME(6)   NOT NULL,

                        PRIMARY KEY (id),
                        CONSTRAINT uk_orders_order_number    UNIQUE (order_number),
                        CONSTRAINT uk_orders_idempotency_key UNIQUE (idempotency_key),
                        INDEX idx_orders_user_id (user_id),
                        INDEX idx_orders_status  (status)
);