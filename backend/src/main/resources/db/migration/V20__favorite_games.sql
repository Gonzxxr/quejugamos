-- Juegos que la persona dice que le gustan (D-50), para quien no tiene horas en Steam o tiene el perfil privado.
-- Aparte de library_entry a proposito: que te guste un juego no quiere decir que lo tengas.
CREATE TABLE user_favorite_game (
    user_id    BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    game_id    BIGINT      NOT NULL REFERENCES game (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, game_id)
);
