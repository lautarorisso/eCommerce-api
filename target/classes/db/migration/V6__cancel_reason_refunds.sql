-- Why a pending order was cancelled (CUSTOMER, EXPIRED, PAYMENT_FAILED).
ALTER TABLE orders ADD COLUMN IF NOT EXISTS cancel_reason varchar(20);

-- Schemas first created by Hibernate may carry a check constraint with the old list of statuses,
-- which would reject the new REFUNDED status.
ALTER TABLE orders DROP CONSTRAINT IF EXISTS orders_status_check;
