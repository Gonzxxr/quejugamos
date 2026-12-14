-- Enriquecimiento del catalogo: datos que vienen de la tienda de la plataforma.

ALTER TABLE game
    -- GAME, DLC, DEMO, SOFTWARE, MUSIC, VIDEO, ADVERTISING, MOD, OTHER o UNKNOWN (todavia no enriquecido).
    -- La biblioteca de un usuario trae cosas que no son juegos; el recomendador filtra por kind = 'GAME'.
    ADD COLUMN kind              VARCHAR(20) NOT NULL DEFAULT 'UNKNOWN',
    ADD COLUMN early_access      BOOLEAN     NOT NULL DEFAULT FALSE,
    ADD COLUMN metacritic_score  SMALLINT CHECK (metacritic_score BETWEEN 0 AND 100),
    -- PENDING: nunca enriquecido. ENRICHED: ok. UNAVAILABLE: la plataforma no tiene ficha (retirado, region, etc.).
    ADD COLUMN enrichment_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN enriched_at       TIMESTAMPTZ,
    ADD CONSTRAINT ck_game_enrichment_status CHECK (enrichment_status IN ('PENDING', 'ENRICHED', 'UNAVAILABLE'));

CREATE INDEX ix_game_enrichment ON game (enrichment_status, enriched_at);

-- Modos de juego, derivados de las categorias de la plataforma.
-- Semantica: "coop" es cualquier cooperativo; coop_online / coop_local solo se marcan si la plataforma
-- lo dice explicitamente (un "Co-op" sin mas datos no se asume online). Idem para pvp.
-- max_players queda NULL: Steam no lo informa.
CREATE TABLE game_mode (
    game_id      BIGINT  PRIMARY KEY REFERENCES game (id) ON DELETE CASCADE,
    singleplayer BOOLEAN NOT NULL DEFAULT FALSE,
    multiplayer  BOOLEAN NOT NULL DEFAULT FALSE,
    coop         BOOLEAN NOT NULL DEFAULT FALSE,
    coop_online  BOOLEAN NOT NULL DEFAULT FALSE,
    coop_local   BOOLEAN NOT NULL DEFAULT FALSE,
    pvp          BOOLEAN NOT NULL DEFAULT FALSE,
    pvp_online   BOOLEAN NOT NULL DEFAULT FALSE,
    pvp_local    BOOLEAN NOT NULL DEFAULT FALSE,
    max_players  SMALLINT
);

-- Requisitos de PC. Los puntajes comparables de CPU/GPU necesitan una base de benchmarks (mas adelante);
-- por ahora se guarda lo que se pudo extraer y el texto original limpio.
CREATE TABLE game_requirements (
    game_id         BIGINT PRIMARY KEY REFERENCES game (id) ON DELETE CASCADE,
    min_ram_mb      INTEGER CHECK (min_ram_mb >= 0),
    min_storage_mb  INTEGER CHECK (min_storage_mb >= 0),
    min_cpu_text    TEXT,
    min_gpu_text    TEXT,
    min_os_text     TEXT,
    raw_minimum     TEXT,
    raw_recommended TEXT
);
