-- Quien invito a quien (D-27). Solo se anota: todavia no hay ningun beneficio atado a esto.
--
-- room_member.invited_by: quien compartio el link con el que entro este integrante (siempre alguien que ya estaba
-- en la sala). Queda vacio si entro tipeando el codigo a mano.
-- app_user.referred_by: quien trajo a esta cuenta a la app. Se anota una sola vez, en la primera sala a la que
-- entra una cuenta nueva por un link, y despues no cambia.
ALTER TABLE room_member ADD COLUMN invited_by BIGINT REFERENCES app_user (id) ON DELETE SET NULL;
ALTER TABLE app_user ADD COLUMN referred_by BIGINT REFERENCES app_user (id) ON DELETE SET NULL;
ALTER TABLE app_user ADD COLUMN referred_at TIMESTAMPTZ;
CREATE INDEX ix_app_user_referred_by ON app_user (referred_by) WHERE referred_by IS NOT NULL;
