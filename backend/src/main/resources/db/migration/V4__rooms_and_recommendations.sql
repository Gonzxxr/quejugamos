-- Salas: un grupo de amigos que quiere jugar junto. Entrar con el codigo es aceptar que el grupo vea las
-- horas de cada uno en las razones de la recomendacion.
CREATE TABLE room (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    owner_id   BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    code       VARCHAR(8)  NOT NULL UNIQUE,
    status     VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    free_only  BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_room_status CHECK (status IN ('OPEN', 'CLOSED'))
);

CREATE TABLE room_member (
    room_id   BIGINT      NOT NULL REFERENCES room (id) ON DELETE CASCADE,
    user_id   BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    joined_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (room_id, user_id)
);
CREATE INDEX ix_room_member_user ON room_member (user_id);

-- Registro de cada recomendacion, desde el dia uno: sin esto no se puede medir la metrica principal
-- (de las recomendaciones aceptadas, cuantas terminan con mas de 2 horas jugadas).
CREATE TABLE recommendation (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    requested_by BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    room_id      BIGINT REFERENCES room (id) ON DELETE SET NULL,
    mode         VARCHAR(10) NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_recommendation_mode CHECK (mode IN ('SOLO', 'GROUP'))
);
CREATE INDEX ix_recommendation_requested_by ON recommendation (requested_by, created_at);

CREATE TABLE recommendation_member (
    recommendation_id BIGINT NOT NULL REFERENCES recommendation (id) ON DELETE CASCADE,
    user_id           BIGINT NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    PRIMARY KEY (recommendation_id, user_id)
);

CREATE TABLE recommendation_item (
    recommendation_id BIGINT       NOT NULL REFERENCES recommendation (id) ON DELETE CASCADE,
    rank              SMALLINT     NOT NULL,
    game_id           BIGINT       NOT NULL REFERENCES game (id) ON DELETE CASCADE,
    score             NUMERIC(5,4) NOT NULL,
    reasons           JSONB        NOT NULL,
    -- Para el feedback ("¿les gusto?") del nivel 3; por ahora queda vacio.
    accepted_at       TIMESTAMPTZ,
    PRIMARY KEY (recommendation_id, rank)
);
CREATE INDEX ix_recommendation_item_game ON recommendation_item (game_id);

-- Cuantos usuarios tienen cada juego. Contarlo en cada pedido recorreria toda library_entry (millones de
-- filas con muchos usuarios); se precalcula y el mantenimiento la refresca cada pocas horas. El indice unico
-- permite refrescarla con CONCURRENTLY, sin bloquear las lecturas.
CREATE MATERIALIZED VIEW game_popularity AS
    SELECT game_id, count(*) AS owners FROM library_entry GROUP BY game_id;
CREATE UNIQUE INDEX ux_game_popularity_game ON game_popularity (game_id);
CREATE INDEX ix_game_popularity_owners ON game_popularity (owners DESC);
