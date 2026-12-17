#!/usr/bin/env bash
# Baja el modelo de embeddings (D-29) a ~/.local/share/quejugamos/models/<modelo>/.
# Son ~130 MB: no se commitean. Solo hace falta donde corre el worker (el que calcula los vectores).
# Uso: scripts/descargar-modelo.sh [modelo]    (por defecto bge-small-en-v1.5; la alternativa es all-MiniLM-L6-v2)
set -euo pipefail

MODELO="${1:-bge-small-en-v1.5}"
DESTINO="${QJ_MODELOS:-$HOME/.local/share/quejugamos/models}/$MODELO"
BASE="https://huggingface.co/Xenova/$MODELO/resolve/main"

mkdir -p "$DESTINO"
for par in "onnx/model.onnx:model.onnx" "tokenizer.json:tokenizer.json"; do
  origen="${par%%:*}"; nombre="${par##*:}"
  if [ -s "$DESTINO/$nombre" ]; then
    echo "ya está: $DESTINO/$nombre"
  else
    echo "bajando $nombre..."
    curl -fL --retry 3 -o "$DESTINO/$nombre.parcial" "$BASE/$origen"
    mv "$DESTINO/$nombre.parcial" "$DESTINO/$nombre"
  fi
done
echo "listo: $DESTINO"
echo "El worker calcula los vectores solo, a los pocos minutos de arrancar."
