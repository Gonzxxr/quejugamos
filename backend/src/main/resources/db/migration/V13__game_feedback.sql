-- "¿Les gustó?" (D-26): una respuesta por persona y juego, igual que los casos de la metrica (D-19).
-- answer es null mientras solo se pospuso ("Ahora no").
CREATE TABLE game_feedback (
    user_id       BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    game_id       BIGINT      NOT NULL REFERENCES game (id) ON DELETE CASCADE,
    answer        VARCHAR(16) CHECK (answer IN ('LOVED', 'OK', 'NOT_FOR_ME',
                                                'NOT_BOUGHT', 'TOO_EXPENSIVE', 'NO_ONE', 'DOESNT_RUN', 'CHANGED_MIND',
                                                'OTHER', 'DECLINED')),
    answered_at   TIMESTAMPTZ,
    snoozes       SMALLINT    NOT NULL DEFAULT 0 CHECK (snoozes >= 0),
    snoozed_until TIMESTAMPTZ,
    PRIMARY KEY (user_id, game_id),
    CHECK ((answer IS NULL) = (answered_at IS NULL))
);
