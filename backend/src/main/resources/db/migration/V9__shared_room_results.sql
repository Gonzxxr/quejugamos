-- Modo grupo en la app (D-15).
-- Resultado completo de cada recomendacion de una sala: todos los integrantes ven exactamente lo mismo que vio
-- quien la pidio (mismos juegos, precios y motivos), sin recalcular. Las del modo solo no lo guardan.
ALTER TABLE recommendation ADD COLUMN result JSONB;

-- "¡Jugamos este!": quien eligio. accepted_at ya existia (V4) para la metrica principal.
ALTER TABLE recommendation_item ADD COLUMN accepted_by BIGINT REFERENCES app_user (id) ON DELETE SET NULL;

CREATE INDEX ix_recommendation_room ON recommendation (room_id, id DESC) WHERE room_id IS NOT NULL;
