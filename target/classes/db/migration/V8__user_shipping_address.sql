-- The customer keeps a default shipping address in the profile; orders copy it when placed.
ALTER TABLE users ADD COLUMN IF NOT EXISTS shipping_address varchar(500);
