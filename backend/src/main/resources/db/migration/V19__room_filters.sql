-- Filtros compartidos de la sala (D-47). filters NULL = nadie los toco todavia. La version sube con cada cambio, para
-- que la app sepa si lo que trae el sondeo es mas nuevo que lo que ya muestra.
ALTER TABLE room
    ADD COLUMN filters            JSONB,
    ADD COLUMN filters_version    INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN filters_changed_by BIGINT REFERENCES app_user (id) ON DELETE SET NULL;
