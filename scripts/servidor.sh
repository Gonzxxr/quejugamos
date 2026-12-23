#!/usr/bin/env bash
# QuéJugamos en el VPS, abierto a internet con Tailscale Funnel (D-31; cómo está armado: docs/vps.md).
#   estado     servicios, salud local y pública, Funnel, memoria
#   logs       sigue los logs de la API y el worker (Ctrl+C sale)
#   apagar     corta el Funnel y apaga el backend (nadie de afuera puede entrar)
#   prender    lo vuelve a prender y a abrir
#   ssh        abre una terminal en el VPS
# El servidor sale de QJ_SERVIDOR o de .env (ver docs/vps.md).
set -euo pipefail

SERVIDOR="${QJ_SERVIDOR:-$(sed -n 's/^QJ_SERVIDOR=//p' "$(dirname "$0")/../.env" 2>/dev/null || true)}"
: "${SERVIDOR:?Falta QJ_SERVIDOR (usuario@servidor) en .env}"
URL="https://cachyos-x8664.tail322502.ts.net:10000"

remoto() { ssh "$SERVIDOR" "export XDG_RUNTIME_DIR=/run/user/\$(id -u); $1"; }

ESPERAR_SALUD='for _ in $(seq 1 60); do curl -sf http://127.0.0.1:8085/actuator/health >/dev/null && exit 0; sleep 2; done; exit 1'

case "${1:-estado}" in
  estado)
    remoto 'for u in quejugamos-web quejugamos-worker; do printf "%-20s %s\n" "$u" "$(systemctl --user is-active $u || true)"; done
      printf "%-20s %s\n" "salud local" "$(curl -s -m 5 http://127.0.0.1:8085/actuator/health || echo sin respuesta)"
      printf "%-20s %s\n" "funnel" "$(tailscale funnel status 2>/dev/null | grep -c "Funnel on" | sed "s/^0$/cerrado/;s/^[1-9].*/abierto/")"
      printf "%-20s %s\n" "commit" "$(cut -c1-12 ~/.local/share/quejugamos/commit 2>/dev/null || echo "sin anotar")"
      printf "%-20s %s\n" "último backup" "$(cat ~/backups/ultimo-en-drive 2>/dev/null || echo "nunca llegó a Drive")"
      printf "%-20s %s\n" "memoria" "$(free -h | awk "/Mem/{print \$3\" de \"\$2}")"'
    printf '%-20s %s\n' "salud pública" "$(curl -s -m 15 "$URL/actuator/health" || echo 'sin respuesta')"
    ;;
  logs)
    remoto 'journalctl --user -f -u quejugamos-web -u quejugamos-worker'
    ;;
  apagar)
    remoto 'tailscale funnel --https=10000 off >/dev/null 2>&1 || true
      systemctl --user disable --now quejugamos-web quejugamos-worker 2>/dev/null'
    echo "Apagado: el Funnel está cerrado y el backend detenido. Sigue apagado hasta './scripts/servidor.sh prender'."
    ;;
  prender)
    remoto "cd ~/Projects/quejugamos && docker compose up -d >/dev/null 2>&1
      systemctl --user enable --now quejugamos-web quejugamos-worker 2>/dev/null
      ( $ESPERAR_SALUD ) || { echo 'El backend no arrancó: ./scripts/servidor.sh logs' >&2; exit 1; }
      tailscale funnel --bg --https=10000 http://127.0.0.1:8085 >/dev/null"
    echo "Prendido en $URL"
    ;;
  ssh)
    exec ssh "$SERVIDOR"
    ;;
  *)
    sed -n '2,8p' "$0" >&2; exit 2
    ;;
esac
