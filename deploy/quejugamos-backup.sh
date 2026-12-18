#!/usr/bin/env bash
# Backup diario de la base (D-36). Corre en el VPS como el usuario quejugamos, con quejugamos-backup.timer.
# Deja la copia en ~/backups (las últimas 7) y la sube a Google Drive con rclone (remoto "drive", acceso
# drive.file: solo ve lo que sube él), donde se guardan 14 días. Si no puede subir, falla: el timer lo anota
# y `servidor.sh estado` muestra hace cuánto fue el último backup que llegó a Drive.
set -euo pipefail

DIR=~/backups
REMOTO="drive:QueJugamos-backups"
mkdir -p "$DIR"
set -a; . ~/Projects/quejugamos/.env; set +a

ARCHIVO="$DIR/quejugamos-$(date +%Y%m%d-%H%M).dump"
docker exec quejugamos-postgres-1 pg_dump -U "$DB_USER" -d "$DB_NAME" -Fc > "$ARCHIVO.parcial"
# Un dump que no se puede leer no sirve: pg_restore --list lo recorre entero sin tocar ninguna base.
docker exec -i quejugamos-postgres-1 pg_restore --list < "$ARCHIVO.parcial" > /dev/null
mv "$ARCHIVO.parcial" "$ARCHIVO"
echo "Copia local: $ARCHIVO ($(du -h "$ARCHIVO" | cut -f1))"

ls -1t "$DIR"/quejugamos-*.dump | tail -n +8 | xargs -r rm --

rclone copy "$ARCHIVO" "$REMOTO"
rclone delete --min-age 14d "$REMOTO"
date -Iseconds > "$DIR/ultimo-en-drive"
echo "Subida a Drive: $REMOTO/$(basename "$ARCHIVO")"
