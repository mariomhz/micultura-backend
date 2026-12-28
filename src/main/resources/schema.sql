-- Runs before Hibernate on every start, so it must stay idempotent.
-- ddl-auto=update cannot relax NOT NULL, and ddl-auto=validate adds nothing.
-- On an empty database these are no-ops and Hibernate creates the table.
ALTER TABLE IF EXISTS eventos ALTER COLUMN precio DROP NOT NULL;
ALTER TABLE IF EXISTS eventos ADD COLUMN IF NOT EXISTS fecha_fin DATE;
ALTER TABLE IF EXISTS eventos ADD COLUMN IF NOT EXISTS agotado BOOLEAN;
ALTER TABLE IF EXISTS eventos ADD COLUMN IF NOT EXISTS fuente VARCHAR(60);
ALTER TABLE IF EXISTS eventos ADD COLUMN IF NOT EXISTS fuente_id VARCHAR(300);
ALTER TABLE IF EXISTS eventos ADD COLUMN IF NOT EXISTS enlace_info VARCHAR(500);
ALTER TABLE IF EXISTS eventos ADD COLUMN IF NOT EXISTS importado_en TIMESTAMP(6) WITH TIME ZONE;
ALTER TABLE IF EXISTS eventos ADD COLUMN IF NOT EXISTS import_retirado BOOLEAN;
