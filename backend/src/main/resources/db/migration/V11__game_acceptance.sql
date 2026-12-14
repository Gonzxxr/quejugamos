-- Metrica principal (D-19): de los juegos que alguien abrio en Steam desde la app o que eligio su grupo, cuantos
-- llegan a mas de 2 horas jugadas en los 14 dias siguientes. Una fila por persona y juego de cada recomendacion.
--   OPENED: la persona toco "Ver en Steam".
--   CHOSEN: el grupo eligio el juego con "¡Jugamos este!" (se anota para cada integrante).
CREATE TABLE game_acceptance (
    recommendation_id BIGINT      NOT NULL REFERENCES recommendation (id) ON DELETE CASCADE,
    game_id           BIGINT      NOT NULL REFERENCES game (id) ON DELETE CASCADE,
    user_id           BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    kind              VARCHAR(10) NOT NULL CHECK (kind IN ('OPENED', 'CHOSEN')),
    accepted_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (recommendation_id, game_id, user_id)
);
CREATE INDEX ix_game_acceptance_user_game ON game_acceptance (user_id, game_id, accepted_at);
CREATE INDEX ix_game_acceptance_recent ON game_acceptance (accepted_at);

-- Lo que ya se habia elegido en salas antes de esta tabla.
INSERT INTO game_acceptance (recommendation_id, game_id, user_id, kind, accepted_at)
SELECT i.recommendation_id, i.game_id, m.user_id, 'CHOSEN', i.accepted_at
FROM recommendation_item i
JOIN recommendation_member m ON m.recommendation_id = i.recommendation_id
WHERE i.accepted_at IS NOT NULL
ON CONFLICT DO NOTHING;
