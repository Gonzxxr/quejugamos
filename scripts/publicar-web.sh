#!/usr/bin/env bash
# Publica la página (web/) en GitHub Pages: rama gh-pages del repo público de instaladores.
# No toca main (de ahí la app instalada busca las actualizaciones).
#
#   ./scripts/publicar-web.sh
set -euo pipefail
cd "$(dirname "$0")/.."

REPO=Gonzxxr/quejugamos-releases
SHA=$(git rev-parse --short HEAD)
ROOT=$(pwd)
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

git clone -q "https://github.com/$REPO.git" "$WORK/site"
cd "$WORK/site"
if git ls-remote --exit-code --heads origin gh-pages >/dev/null 2>&1; then
  git checkout -q gh-pages
else
  git checkout -q --orphan gh-pages
fi
git rm -rqf --ignore-unmatch . >/dev/null
cd "$ROOT"
# Todo menos el README (es para el repo, no para la página).
rsync -a --exclude README.md web/ "$WORK/site/"
touch "$WORK/site/.nojekyll"
cd "$WORK/site"
git add -A
if git diff --cached --quiet; then
  echo "La página publicada ya está al día."
  exit 0
fi
git commit -q -m "Página ($SHA)"
git push -q origin gh-pages
echo "Publicada: https://gonzxxr.github.io/quejugamos-releases/ (GitHub tarda uno o dos minutos en actualizarla)"
