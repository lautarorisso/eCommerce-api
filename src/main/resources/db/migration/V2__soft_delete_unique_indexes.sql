-- Columns added after the first releases (no-ops on databases that already have them).
ALTER TABLE users ADD COLUMN IF NOT EXISTS deleted_at timestamp(6);
ALTER TABLE categories ADD COLUMN IF NOT EXISTS deleted_at timestamp(6);
ALTER TABLE products ADD COLUMN IF NOT EXISTS deleted_at timestamp(6);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS shipping_address varchar(500);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS tracking_number varchar(255);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS paid_at timestamp(6);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS shipped_at timestamp(6);
ALTER TABLE order_items ADD COLUMN IF NOT EXISTS product_name varchar(255);

-- Uniqueness must only apply to non-deleted rows (soft delete). Drop the old full unique
-- constraints whatever name Hibernate gave them and replace them with partial unique indexes.
DO $$
DECLARE
    r record;
BEGIN
    FOR r IN
        SELECT con.conname, rel.relname
        FROM pg_constraint con
        JOIN pg_class rel ON rel.oid = con.conrelid
        JOIN pg_namespace ns ON ns.oid = rel.relnamespace
        WHERE con.contype = 'u'
          AND rel.relname IN ('users', 'categories')
          AND ns.nspname = current_schema()
    LOOP
        EXECUTE format('ALTER TABLE %I DROP CONSTRAINT %I', r.relname, r.conname);
    END LOOP;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS ux_users_email_active ON users (email) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_categories_name_active ON categories (name) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_products_name_active ON products (name) WHERE deleted_at IS NULL;
