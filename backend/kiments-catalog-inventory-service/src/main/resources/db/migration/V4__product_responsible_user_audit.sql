-- Preserve existing product data and timestamps. Historical authors are unknown.
ALTER TABLE catalog_inventory.products
    ADD COLUMN created_by VARCHAR(100) NOT NULL DEFAULT 'LEGACY_UNKNOWN',
    ADD COLUMN updated_by VARCHAR(100) NOT NULL DEFAULT 'LEGACY_UNKNOWN';

-- New writes must supply audit values; JPA obtains them from the authenticated actor.
ALTER TABLE catalog_inventory.products ALTER COLUMN created_by DROP DEFAULT;
ALTER TABLE catalog_inventory.products ALTER COLUMN updated_by DROP DEFAULT;

COMMENT ON COLUMN catalog_inventory.products.created_by IS 'Creator user UUID; LEGACY_UNKNOWN for pre-audit records, SYSTEM for internal writes';
COMMENT ON COLUMN catalog_inventory.products.updated_by IS 'Last editor user UUID; LEGACY_UNKNOWN for pre-audit records, SYSTEM for internal writes';
