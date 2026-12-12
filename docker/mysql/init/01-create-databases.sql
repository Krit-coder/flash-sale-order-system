-- Runs automatically ONLY the first time the MySQL volume is created
CREATE DATABASE IF NOT EXISTS order_db;
CREATE DATABASE IF NOT EXISTS inventory_db;
CREATE DATABASE IF NOT EXISTS payment_db;

-- The app user (created from MYSQL_USER) gets access to these 3 databases only
GRANT ALL PRIVILEGES ON order_db.*     TO 'flashsale'@'%';
GRANT ALL PRIVILEGES ON inventory_db.* TO 'flashsale'@'%';
GRANT ALL PRIVILEGES ON payment_db.*   TO 'flashsale'@'%';
FLUSH PRIVILEGES;