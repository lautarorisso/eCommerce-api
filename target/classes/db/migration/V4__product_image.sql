-- Illustration or photo shown on the product page and in the catalog. Optional.
ALTER TABLE products ADD COLUMN IF NOT EXISTS image_url varchar(300);
