-- speeds up: WHERE product_code = ? GROUP BY status
CREATE INDEX idx_orders_product_status ON orders (product_code, status);