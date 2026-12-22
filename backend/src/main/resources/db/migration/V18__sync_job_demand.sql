-- Demanda de un trabajo: cuantas veces se pidio mientras estaba pendiente (D-43). Las fichas de juegos que
-- trae mucha gente pasan adelante de las que pidio uno solo, dentro de la misma prioridad.
ALTER TABLE sync_job ADD COLUMN demand integer NOT NULL DEFAULT 1 CHECK (demand >= 1);

DROP INDEX ix_sync_job_pending;
CREATE INDEX ix_sync_job_pending ON sync_job (priority, demand DESC, run_after, id) WHERE status = 'PENDING';
