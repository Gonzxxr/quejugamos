-- Un intento de sincronizar que encontro el perfil privado no trae datos: no tiene que arrancar el
-- enfriamiento largo (6 h). last_synced_at pasa a contar solo los syncs con datos; last_attempted_at cuenta
-- todos, para el enfriamiento corto de los privados y para que el seguimiento diario no los reintente.
ALTER TABLE linked_account ADD COLUMN last_attempted_at TIMESTAMPTZ;
UPDATE linked_account SET last_attempted_at = last_synced_at;
UPDATE linked_account SET last_synced_at = NULL WHERE sync_status = 'PRIVATE_PROFILE';
