#!/usr/bin/env bash
# Autoriza el backup a Google Drive (D-36): abre el navegador para elegir la cuenta de Google, y guarda el permiso
# directo en el VPS (~/.config/rclone/rclone.conf del usuario quejugamos), sin mostrarlo en pantalla.
# El permiso es drive.file: rclone solo ve los archivos que sube él, no el resto del Drive.
#   ./scripts/autorizar-drive.sh [ruta a rclone]     (rclone tiene que estar en esta PC, para el navegador)
# Usa la app propia de Google Cloud (proyecto quejugamos-backups): pide el ID y el secreto de cliente sin mostrarlos.
# La app compartida de rclone choca seguido con el límite de Google ("rate_limit_exceeded").
set -euo pipefail

RCLONE="${1:-rclone}"
SERVIDOR="${QJ_SERVIDOR:-$(sed -n 's/^QJ_SERVIDOR=//p' "$(dirname "$0")/../.env" 2>/dev/null || true)}"
: "${SERVIDOR:?Falta QJ_SERVIDOR (usuario@servidor) en .env}"
command -v "$RCLONE" >/dev/null || { echo "Falta rclone en esta PC (pacman -S rclone, o pasá la ruta)." >&2; exit 1; }

read -rp "ID de cliente de Google: " CLIENT_ID
read -rsp "Secreto de cliente (no se ve al escribir): " CLIENT_SECRET; echo
[[ -n "$CLIENT_ID" && -n "$CLIENT_SECRET" ]] || { echo "Faltan el ID o el secreto." >&2; exit 1; }

echo "Se abre el navegador: elegí la cuenta de Google donde querés los backups y aceptá."
# El link del navegador sale por stderr (se ve); el permiso sale por stdout (se captura, no se muestra).
# Las versiones nuevas de rclone piden las opciones en base64 URL sin relleno (las viejas aceptaban el JSON tal cual).
OPCIONES=$(python3 -c 'import json,sys; print(json.dumps({"scope":"drive.file","client_id":sys.argv[1],"client_secret":sys.argv[2]}))' \
  "$CLIENT_ID" "$CLIENT_SECRET" | tr -d '\n' | base64 -w0 | tr '+/' '-_' | tr -d '=')
SALIDA=$("$RCLONE" authorize "drive" "$OPCIONES")
# rclone lo da como JSON o, en versiones nuevas, codificado en base64. Se saca sin mostrarlo.
TOKEN=$(printf '%s\n' "$SALIDA" | python3 -I -c '
import base64, json, sys
lines = [l.strip() for l in sys.stdin.read().splitlines()]
try:
    blob = lines[lines.index(next(l for l in lines if l.startswith("Paste the following"))) + 1]
except (StopIteration, IndexError):
    sys.exit("no aparece el bloque \"Paste the following\" en la salida de rclone")
def token_from(data):
    if "access_token" in data:
        return json.dumps(data)
    for key in ("token", "Token"):
        if key in data:
            value = data[key]
            return value if isinstance(value, str) else json.dumps(value)
    sys.exit("formato desconocido; claves: " + ", ".join(sorted(data)))
if blob.startswith("{"):
    print(token_from(json.loads(blob)))
else:
    print(token_from(json.loads(base64.urlsafe_b64decode(blob + "=" * (-len(blob) % 4)))))
') || { echo "No se pudo leer el permiso que devolvió rclone." >&2; exit 1; }

printf '[drive]\ntype = drive\nscope = drive.file\nclient_id = %s\nclient_secret = %s\ntoken = %s\n' \
  "$CLIENT_ID" "$CLIENT_SECRET" "$TOKEN" |
  ssh "$SERVIDOR" 'umask 077; mkdir -p ~/.config/rclone && cat > ~/.config/rclone/rclone.conf'
ssh "$SERVIDOR" 'rclone mkdir drive:QueJugamos-backups && rclone lsd drive: | grep -q QueJugamos-backups' \
  && echo "Listo: el VPS puede subir a la carpeta QueJugamos-backups de tu Drive." \
  || { echo "El permiso quedó guardado pero el VPS no pudo entrar a Drive." >&2; exit 1; }
