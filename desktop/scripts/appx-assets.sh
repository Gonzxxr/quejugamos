#!/usr/bin/env bash
# Genera las imágenes del paquete de la Microsoft Store (build/appx/) a partir de build/icon.png.
# Sin esto, electron-builder usa unas de ejemplo con el logo de Electron. Necesita ImageMagick (magick).
set -euo pipefail
cd "$(dirname "$0")/.."
SRC=build/icon.png
OUT=build/appx
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
rm -f "$OUT"/*.png
mkdir -p "$OUT"
# El ícono sin el margen transparente: el cuadrado lima de punta a punta.
magick "$SRC" -trim +repage "$TMP/icon.png"

# icono NOMBRE ANCHO ALTO PROPORCION: el ícono ocupa PROPORCION del lado más corto, centrado, fondo transparente
# (el fondo de los mosaicos lo pone Windows con el color de la app).
icono() {
  local side
  side=$(python3 -c "print(round(min($2, $3) * $4))")
  magick "$TMP/icon.png" -resize "${side}x${side}" -background none -gravity center -extent "$2x$3" "$OUT/$1.png"
}

for s in 100 200 400; do
  f=$(python3 -c "print($s/100)")
  icono "Square44x44Logo.scale-$s" $(python3 -c "print(round(44*$f), round(44*$f))") 0.92
  icono "Square150x150Logo.scale-$s" $(python3 -c "print(round(150*$f), round(150*$f))") 0.6
  icono "StoreLogo.scale-$s" $(python3 -c "print(round(50*$f), round(50*$f))") 1.0
done
for s in 100 200; do
  f=$(python3 -c "print($s/100)")
  icono "Wide310x150Logo.scale-$s" $(python3 -c "print(round(310*$f), round(150*$f))") 0.6
  icono "LargeTile.scale-$s" $(python3 -c "print(round(310*$f), round(310*$f))") 0.5
  icono "SmallTile.scale-$s" $(python3 -c "print(round(71*$f), round(71*$f))") 0.7
done
# Barra de tareas y lista de apps: tamaños exactos, también sin el "plato" de fondo.
for t in 16 24 32 48 256; do
  icono "Square44x44Logo.targetsize-$t" $t $t 1.0
  cp "$OUT/Square44x44Logo.targetsize-$t.png" "$OUT/Square44x44Logo.targetsize-${t}_altform-unplated.png"
done
ls "$OUT" | wc -l
