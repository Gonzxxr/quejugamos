#!/usr/bin/env bash
# QuéJugamos como servicio en esta PC, abierto a internet con Tailscale Funnel (D-25).
#   instalar   instala los servicios, el JAR, el Funnel y el arranque sin iniciar sesión (una vez)
#   estado     servicios, salud local y pública, Funnel
#   logs       sigue los logs de la API y el worker (Ctrl+C sale)
#   apagar     corta el Funnel y apaga el backend (nadie de afuera puede entrar)
#   prender    lo vuelve a prender y a abrir
set -euo pipefail
cd "$(dirname "$0")/.."

PORT=8085
FUNNEL_PORT=10000
UNITS=(quejugamos-web quejugamos-worker)
HOST=$(tailscale status --self --json | python3 -c 'import json,sys; print(json.load(sys.stdin)["Self"]["DNSName"].rstrip("."))')
URL="https://$HOST:$FUNNEL_PORT"

esperar_salud() {
  for _ in $(seq 1 60); do
    curl -sf "http://127.0.0.1:$PORT/actuator/health" >/dev/null && return 0
    sleep 2
  done
  return 1
}

abrir_funnel() { tailscale funnel --bg --https=$FUNNEL_PORT "http://127.0.0.1:$PORT" >/dev/null; }
cerrar_funnel() { tailscale funnel --https=$FUNNEL_PORT off >/dev/null 2>&1 || true; }

case "${1:-estado}" in
  instalar)
    mkdir -p ~/.config/systemd/user ~/.config/quejugamos ~/.local/share/quejugamos
    printf 'PUBLIC_BASE_URL=%s\n' "$URL" > ~/.config/quejugamos/servicio.env
    cp deploy/quejugamos-web.service deploy/quejugamos-worker.service ~/.config/systemd/user/
    systemctl --user daemon-reload
    docker compose up -d
    ./scripts/desplegar.sh --sin-reiniciar
    systemctl --user enable --now "${UNITS[@]}"
    esperar_salud || { echo "El backend no arrancó: ./scripts/servidor.sh logs" >&2; exit 1; }
    abrir_funnel
    loginctl enable-linger "$USER" || echo "Aviso: no se pudo activar el arranque sin iniciar sesión (loginctl enable-linger)." >&2
    echo "Listo: QuéJugamos queda prendido en $URL (también después de reiniciar la PC)."
    ;;
  estado)
    for u in "${UNITS[@]}"; do printf '%-20s %s\n' "$u" "$(systemctl --user is-active "$u" || true)"; done
    printf '%-20s %s\n' "salud local" "$(curl -s -m 5 "http://127.0.0.1:$PORT/actuator/health" || echo 'sin respuesta')"
    printf '%-20s %s\n' "salud pública" "$(curl -s -m 15 "$URL/actuator/health" || echo 'sin respuesta')"
    printf '%-20s %s\n' "arranque sin sesión" "$(loginctl show-user "$USER" -p Linger --value)"
    ;;
  logs)
    journalctl --user -f -u quejugamos-web -u quejugamos-worker
    ;;
  apagar)
    cerrar_funnel
    systemctl --user stop "${UNITS[@]}"
    echo "Apagado: el Funnel está cerrado y el backend detenido. Sigue apagado hasta './scripts/servidor.sh prender'."
    systemctl --user disable "${UNITS[@]}" >/dev/null 2>&1
    ;;
  prender)
    docker compose up -d
    systemctl --user enable --now "${UNITS[@]}"
    esperar_salud || { echo "El backend no arrancó: ./scripts/servidor.sh logs" >&2; exit 1; }
    abrir_funnel
    echo "Prendido en $URL"
    ;;
  *)
    sed -n '2,8p' "$0" >&2; exit 2
    ;;
esac
