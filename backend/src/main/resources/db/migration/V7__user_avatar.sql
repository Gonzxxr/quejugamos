-- Avatar de Steam (avatarfull) que se trae en cada sincronizacion junto con el nombre. NULL hasta el primer sync.
ALTER TABLE app_user ADD COLUMN avatar_url TEXT;
