-- Filtro de hardware (D-17).

-- Nivel minimo de cada juego, calculado desde el texto de los requisitos con la tabla curada (hardware/gpus.csv)
-- y las reglas de procesadores. tiers_version dice con que version de la tabla se calculo: si la tabla cambia,
-- el worker los recalcula.
ALTER TABLE game_requirements
    ADD COLUMN min_gpu_tier      SMALLINT CHECK (min_gpu_tier BETWEEN 1 AND 12),
    ADD COLUMN min_gpu_name      VARCHAR(160),
    ADD COLUMN min_gpu_estimated BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN min_cpu_tier      SMALLINT CHECK (min_cpu_tier BETWEEN 1 AND 12),
    ADD COLUMN tiers_version     INTEGER;

-- La PC de cada usuario, solo si dio permiso (la app la detecta y la manda). Se guarda lo que informo la PC (y la
-- placa elegida a mano, si la deteccion se equivoco); el nivel se calcula al leer, asi nunca queda uno viejo si la
-- tabla cambia. DELETE /me/hardware la borra.
CREATE TABLE user_hardware (
    user_id         BIGINT PRIMARY KEY REFERENCES app_user (id) ON DELETE CASCADE,
    gpu_raw         TEXT[]       NOT NULL DEFAULT '{}',
    gpu_manual_name VARCHAR(160),
    cpu_raw         VARCHAR(200),
    ram_mb          INTEGER CHECK (ram_mb > 0),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
