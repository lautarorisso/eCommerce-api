-- Stable identity of the sandbox catalog. The demo reset finds its products and categories by this key,
-- not by name, so visitors renaming, deleting or re-creating them cannot break the reset.
-- Rows created by visitors have no key and are removed by the reset.
ALTER TABLE products ADD COLUMN IF NOT EXISTS demo_key varchar(120);
ALTER TABLE categories ADD COLUMN IF NOT EXISTS demo_key varchar(120);
CREATE UNIQUE INDEX IF NOT EXISTS ux_products_demo_key ON products (demo_key);
CREATE UNIQUE INDEX IF NOT EXISTS ux_categories_demo_key ON categories (demo_key);
