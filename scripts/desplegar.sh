#!/usr/bin/env bash
# Sube el backend actual al servicio (D-25): arma el JAR, lo reemplaza y reinicia. Si la versión nueva no responde,
# vuelve a la anterior. Los tests los corre CI en cada push; acá solo se compila.
#   --sin-reiniciar   solo deja el JAR en su lugar (lo usa servidor.sh instalar)
#   --jar <archivo>   usa ese JAR en vez de compilar (para probar la vuelta atrás)
set -euo pipefail
cd "$(dirname "$0")/.."

PORT=8085
DEST=~/.local/share/quejugamos
REINICIAR=1
JAR=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    --sin-reiniciar) REINICIAR=0 ;;
    --jar) JAR="$2"; shift ;;
    *) echo "Opción desconocida: $1" >&2; exit 2 ;;
  esac
  shift
done

if [[ -z "$JAR" ]]; then
  (cd backend && ./mvnw -q -DskipTests clean package)
  JAR=$(ls backend/target/quejugamos-*.jar | grep -v plain | head -1)
  ORIGEN="$(git rev-parse --short HEAD)$(git diff --quiet HEAD -- backend || echo ' (con cambios sin commitear)')"
else
  ORIGEN="$JAR"
fi

mkdir -p "$DEST"
[[ -f "$DEST/quejugamos.jar" ]] && cp "$DEST/quejugamos.jar" "$DEST/quejugamos.anterior.jar"
cp "$JAR" "$DEST/quejugamos.jar.nuevo" && mv "$DEST/quejugamos.jar.nuevo" "$DEST/quejugamos.jar"
echo "JAR nuevo: $ORIGEN"
[[ $REINICIAR == 1 ]] || exit 0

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
  echo "Desplegado: el backend responde."
  exit 0
fi

echo "La versión nueva no arrancó. Vuelvo a la anterior..." >&2
if [[ -f "$DEST/quejugamos.anterior.jar" ]]; then
  cp "$DEST/quejugamos.anterior.jar" "$DEST/quejugamos.jar"
  systemctl --user restart quejugamos-web quejugamos-worker
  if sano; then
    echo "Volvió la versión anterior y responde. Revisá: journalctl --user -u quejugamos-web -n 100" >&2
  else
    echo "Tampoco arrancó la anterior. Revisá: ./scripts/servidor.sh logs" >&2
  fi
fi
exit 1
