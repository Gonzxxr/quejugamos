#!/usr/bin/env bash
# Sube el backend actual al VPS (D-31): arma el JAR acá, lo copia, lo reemplaza y reinicia. Si la versión nueva no
# responde, vuelve a la anterior. Los tests los corre CI en cada push; acá solo se compila.
#   --jar <archivo>   usa ese JAR en vez de compilar (lo usa el CD, y sirve para probar la vuelta atrás)
# El servidor sale de QJ_SERVIDOR o de .env (ver docs/vps.md). QJ_COMMIT dice de qué commit es
# el JAR de --jar; queda anotado en el VPS (~/.local/share/quejugamos/commit) y el CD lo usa para no repetir.
set -euo pipefail
cd "$(dirname "$0")/.."

SERVIDOR="${QJ_SERVIDOR:-$(sed -n 's/^QJ_SERVIDOR=//p' .env 2>/dev/null || true)}"
: "${SERVIDOR:?Falta QJ_SERVIDOR (usuario@servidor) en .env}"
JAR=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    --jar) JAR="$2"; shift ;;
    *) echo "Opción desconocida: $1" >&2; exit 2 ;;
  esac
  shift
done

if [[ -z "$JAR" ]]; then
  (cd backend && ./mvnw -q -DskipTests clean package)
  JAR=$(ls backend/target/quejugamos-*.jar | grep -v plain | head -1)
  COMMIT="$(git rev-parse HEAD)$(git diff --quiet HEAD -- backend || echo '+cambios-sin-commitear')"
  ORIGEN="$COMMIT"
else
  COMMIT="${QJ_COMMIT:-desconocido}"
  ORIGEN="$JAR ($COMMIT)"
fi

scp -q "$JAR" "${SERVIDOR}:.local/share/quejugamos/quejugamos.jar.subido"
echo "JAR subido: $ORIGEN"

# Del lado del VPS: guarda el anterior, pone el nuevo, reinicia y mira la salud.
ssh "$SERVIDOR" bash -s -- "$COMMIT" <<'REMOTO'
set -euo pipefail
COMMIT="$1"
export XDG_RUNTIME_DIR=/run/user/$(id -u)
PORT=8085
DEST=~/.local/share/quejugamos
[[ -f "$DEST/quejugamos.jar" ]] && cp "$DEST/quejugamos.jar" "$DEST/quejugamos.anterior.jar"
mv "$DEST/quejugamos.jar.subido" "$DEST/quejugamos.jar"

reinicios() { systemctl --user show -p NRestarts --value quejugamos-web; }

# Sano si responde. Roto si el proceso se cayó y systemd tuvo que relanzarlo (con Restart=on-failure nunca queda
# "failed", así que se mira el contador de reinicios), o si no responde en dos minutos.
sano() {
  local base
  base=$(reinicios)
  for _ in $(seq 1 60); do
    curl -sf "http://127.0.0.1:$PORT/actuator/health" >/dev/null && return 0
    [[ $(reinicios) != "$base" ]] && return 1
    sleep 2
  done
  return 1
}

systemctl --user restart quejugamos-web quejugamos-worker
if sano; then
  [[ -f "$DEST/commit" ]] && cp "$DEST/commit" "$DEST/commit.anterior"
  echo "$COMMIT" > "$DEST/commit"
  echo "Desplegado: el backend responde."
  exit 0
fi

echo "La versión nueva no arrancó. Vuelvo a la anterior..." >&2
if [[ -f "$DEST/quejugamos.anterior.jar" ]]; then
  cp "$DEST/quejugamos.anterior.jar" "$DEST/quejugamos.jar"
  systemctl --user restart quejugamos-web quejugamos-worker
  if sano; then
    echo "Volvió la versión anterior y responde. Revisá: ./scripts/servidor.sh logs" >&2
  else
    echo "Tampoco arrancó la anterior. Revisá: ./scripts/servidor.sh logs" >&2
  fi
fi
exit 1
REMOTO
