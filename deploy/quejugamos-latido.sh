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

# Dentro del VPS el nombre lleva a la red de Tailscale, sin pasar por el Funnel. La IP pública se pide a un DNS de afuera.
IP=$(curl -sf -m 10 "https://dns.google/resolve?name=$HOST&type=A" | grep -oE '"data":"[0-9.]+"' | head -1 | grep -oE '[0-9.]+')
[[ -n "$IP" ]] || { echo "No se encontró la IP pública de $HOST" >&2; exit 1; }
curl -sf -m 15 --retry 2 --resolve "$HOST:$PUERTO:$IP" "https://$HOST:$PUERTO/actuator/health" | grep -q '"status":"UP"' \
  || { echo "La dirección pública no responde bien" >&2; exit 1; }

[[ "$(docker exec quejugamos-redis-1 redis-cli exists alertas:ultima-revision)" == 1 ]] \
  || { echo "El worker no está revisando" >&2; exit 1; }

curl -sf -m 10 --retry 3 -o /dev/null "$ALERTS_HEARTBEAT_URL"
