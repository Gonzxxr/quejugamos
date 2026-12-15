-- La metrica (D-19) cuenta las horas jugadas DESDE que se eligio el juego, no las totales: con "Lo tenemos todos"
-- (D-23) se pueden elegir juegos que alguien ya jugo cientos de horas, y eso no puede contar como exito al instante.
ALTER TABLE game_acceptance ADD COLUMN baseline_minutes INT NOT NULL DEFAULT 0 CHECK (baseline_minutes >= 0);

-- Lo ya anotado: la ultima foto de horas antes del dia en que se eligio (si no hay, 0: eran juegos nuevos).
UPDATE game_acceptance a SET baseline_minutes = COALESCE((
    SELECT s.playtime_minutes FROM playtime_snapshot s
    WHERE s.user_id = a.user_id AND s.game_id = a.game_id
      AND s.taken_on < (a.accepted_at AT TIME ZONE 'UTC')::date
    ORDER BY s.taken_on DESC LIMIT 1), 0);
