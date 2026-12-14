#!/usr/bin/env bash
# Abre QuéJugamos a internet con Tailscale Funnel para probar con amigos, y lo cierra al cortar (Ctrl+C).
# Levanta Postgres/Redis, el backend (web + worker) y Funnel en el puerto 10000 -> 127.0.0.1:8080.
# Mientras corre, el backend usa la URL pública como PUBLIC_BASE_URL (el login de Steam vuelve ahí); el .env
# queda con localhost para desarrollar solo.
set -euo pipefail
cd "$(dirname "$0")/.."

FUNNEL_PORT=10000
HOST=$(tailscale status --self --json | python3 -c 'import json,sys; print(json.load(sys.stdin)["Self"]["DNSName"].rstrip("."))')
URL="https://$HOST:$FUNNEL_PORT"
if ss -ltn 'sport = :8080' | grep -q LISTEN; then
  echo "El puerto 8080 ya está en uso (¿el backend ya corre, o el agente del taller?). Cerralo y probá de nuevo." >&2
  exit 1
fi

docker compose up -d
set -a; source .env; set +a
export PUBLIC_BASE_URL="$URL"

cleanup() {
  echo
  tailscale funnel --https=$FUNNEL_PORT off >/dev/null 2>&1 || true
  # Cada backend corre en su propio grupo de procesos: así se corta también el java que lanza mvnw.
  [[ -n "${WEB:-}" ]] && kill -- -"$WEB" 2>/dev/null || true
  [[ -n "${WORKER:-}" ]] && kill -- -"$WORKER" 2>/dev/null || true
  echo "Funnel cerrado y backend detenido. QuéJugamos ya no está abierto a internet."
}
trap cleanup EXIT INT TERM

setsid bash -c 'cd backend && exec ./mvnw -q spring-boot:run -Dspring-boot.run.profiles=web' &
WEB=$!
setsid bash -c 'cd backend && SERVER_PORT=8081 exec ./mvnw -q spring-boot:run -Dspring-boot.run.profiles=worker' &
WORKER=$!

echo "Esperando al backend..."
for _ in $(seq 1 90); do
  curl -sf http://localhost:8080/actuator/health >/dev/null && break
  sleep 2
done
curl -sf http://localhost:8080/actuator/health >/dev/null || { echo "El backend no arrancó." >&2; exit 1; }

tailscale funnel --bg --https=$FUNNEL_PORT http://127.0.0.1:8080 >/dev/null
echo
echo "Listo: QuéJugamos está abierto en $URL"
echo "Tus amigos ya pueden entrar con la app. Ctrl+C para cerrar todo."
wait
