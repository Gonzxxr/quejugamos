-- Invitaciones dentro de la app (D-27, paso 2).

-- Amigos de Steam de cada cuenta, copiados por el worker junto con la biblioteca. La amistad en Steam es mutua: con
-- que uno de los dos tenga la lista publica alcanza para que se vean.
CREATE TABLE account_friend (
    linked_account_id  BIGINT      NOT NULL REFERENCES linked_account (id) ON DELETE CASCADE,
    friend_external_id VARCHAR(64) NOT NULL,
    PRIMARY KEY (linked_account_id, friend_external_id)
);
CREATE INDEX ix_account_friend_external ON account_friend (friend_external_id);

-- NULL: todavia no se pidio; TRUE: Steam no la muestra (lista privada); FALSE: se pudo leer.
ALTER TABLE linked_account ADD COLUMN friends_private BOOLEAN;

-- Una invitacion de una persona a otra para una sala. Pendiente hasta que la acepte o la rechace.
CREATE TABLE room_invite (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    room_id      BIGINT      NOT NULL REFERENCES room (id) ON DELETE CASCADE,
    from_user    BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    to_user      BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    status       VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    responded_at TIMESTAMPTZ,
    CONSTRAINT ck_room_invite_status CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED')),
    CONSTRAINT ck_room_invite_not_self CHECK (from_user <> to_user)
);
-- A lo sumo una invitacion pendiente por persona y sala (invitar dos veces no la duplica).
CREATE UNIQUE INDEX ux_room_invite_pending ON room_invite (room_id, to_user) WHERE status = 'PENDING';
CREATE INDEX ix_room_invite_to_pending ON room_invite (to_user) WHERE status = 'PENDING';
