-- Stock states: products.stock stays the AVAILABLE quantity; reserved and sold are tracked separately.
ALTER TABLE products ADD COLUMN IF NOT EXISTS reserved_stock integer NOT NULL DEFAULT 0;
ALTER TABLE products ADD COLUMN IF NOT EXISTS sold_stock integer NOT NULL DEFAULT 0;

-- Per-order reservation state (makes release/commit idempotent) and payment data.
ALTER TABLE orders ADD COLUMN IF NOT EXISTS stock_status varchar(20) NOT NULL DEFAULT 'NONE';
ALTER TABLE orders ADD COLUMN IF NOT EXISTS payment_method varchar(20);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS reservation_expires_at timestamp(6);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS payment_id varchar(64);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS payment_status varchar(32);

-- Existing orders already had their stock taken at creation: pending ones count as reserved
-- (with the old 24h window), cancelled ones as released and the rest as sold.
UPDATE orders SET
    stock_status = CASE status WHEN 'PENDING' THEN 'RESERVED' WHEN 'CANCELLED' THEN 'RELEASED' ELSE 'COMMITTED' END,
    payment_method = CASE status WHEN 'PENDING' THEN 'TRANSFER' ELSE payment_method END,
    reservation_expires_at = CASE status WHEN 'PENDING' THEN created_at + interval '24 hours' ELSE reservation_expires_at END
WHERE stock_status = 'NONE';

UPDATE products p SET
    reserved_stock = COALESCE((SELECT SUM(oi.quantity) FROM order_items oi JOIN orders o ON o.id = oi.order_id
                               WHERE oi.product_id = p.id AND o.stock_status = 'RESERVED'), 0),
    sold_stock = COALESCE((SELECT SUM(oi.quantity) FROM order_items oi JOIN orders o ON o.id = oi.order_id
                           WHERE oi.product_id = p.id AND o.stock_status = 'COMMITTED'), 0);
