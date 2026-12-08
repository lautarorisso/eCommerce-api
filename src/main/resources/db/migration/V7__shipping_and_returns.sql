-- The customer gives the shipping address when ordering; the store records delivery and returns.
ALTER TABLE orders ADD COLUMN IF NOT EXISTS delivered_at timestamp(6);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS return_reason varchar(30);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS return_comment varchar(500);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS return_requested_at timestamp(6);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS return_tracking_number varchar(40);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS return_rejection_reason varchar(300);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS returned_at timestamp(6);
