#!/usr/bin/env bash
# Señal de vida para healthchecks.io (D-44). Corre en el VPS cada 5 minutos con quejugamos-latido.timer.
# Solo avisa "estoy bien" si la dirección pública responde desde internet y el worker está revisando. Si algo
# falla no manda nada, y healthchecks.io avisa al celular: así también se entera si se apaga el VPS entero.
set -euo pipefail

set -a; . ~/.config/quejugamos/servicio.env; set +a
if [[ -z "${ALERTS_HEARTBEAT_URL:-}" ]]; then echo "Sin ALERTS_HEARTBEAT_URL: no hay a quién avisar"; exit 0; fi

HOST_PUERTO="${PUBLIC_BASE_URL#https://}"; HOST_PUERTO="${HOST_PUERTO%%/*}"
HOST="${HOST_PUERTO%%:*}"; PUERTO="${HOST_PUERTO##*:}"
[[ "$PUERTO" == "$HOST" ]] && PUERTO=443

# Dentro del VPS el nombre lleva a la red de Tailscale, sin pasar por el Funnel. Las IP públicas se piden a un DNS de afuera.
IPS=$(curl -sSf -m 10 "https://dns.google/resolve?name=$HOST&type=A" | grep -oE '"data":"[0-9.]+"' | grep -oE '[0-9.]+' | sort -u) || true
[[ -n "$IPS" ]] || { echo "No se encontró la IP pública de $HOST" >&2; exit 1; }

# El Funnel tiene varias entradas y a veces falla una sola: se prueban todas a la vez y alcanza con que responda una.
# De cada falla queda anotado en qué paso se cortó (conexión, TLS o respuesta):
# journalctl --user -u quejugamos-latido | grep -E "Falla la entrada|no responde bien"
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
probar() {
  local ip=$1 salida=0 medidas
  medidas=$(curl -sSf -m 15 --retry 2 --resolve "$HOST:$PUERTO:$ip" -o "$TMP/$ip.cuerpo" \
    -w 'http=%{http_code} conexion=%{time_connect}s tls=%{time_appconnect}s total=%{time_total}s' \
    "https://$HOST:$PUERTO/actuator/health" 2>"$TMP/$ip.error") || salida=$?
  if (( salida == 0 )) && grep -q '"status":"UP"' "$TMP/$ip.cuerpo"; then touch "$TMP/$ip.ok"; return; fi
  echo "Falla la entrada $ip: curl=$salida $medidas error=[$(tr '\n' ' ' <"$TMP/$ip.error" | cut -c1-300)]" \
    "respuesta=[$(head -c 200 "$TMP/$ip.cuerpo" 2>/dev/null | tr '\n' ' ')]" >&2
}
for ip in $IPS; do probar "$ip" & done
wait
if ! compgen -G "$TMP/*.ok" >/dev/null; then
  LOCAL=$(curl -s -m 5 -o /dev/null -w '%{http_code}' http://127.0.0.1:8085/actuator/health) || true
  echo "La dirección pública no responde bien por ninguna entrada (api_local=$LOCAL)" >&2
  exit 1
fi

[[ "$(docker exec quejugamos-redis-1 redis-cli exists alertas:ultima-revision)" == 1 ]] \
  || { echo "El worker no está revisando" >&2; exit 1; }

curl -sSf -m 10 --retry 3 -o /dev/null "$ALERTS_HEARTBEAT_URL"
