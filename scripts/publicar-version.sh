#!/usr/bin/env bash
# Publica una versión nueva de la app de escritorio (D-18). Las apps instaladas la bajan solas.
#
#   ./scripts/publicar-version.sh 0.2.0 "Mi PC: avisa si cada juego corre en tu compu"
#
# 1. Sube la versión en desktop/package.json, hace commit y el tag desktop-vX.Y.Z, y los empuja.
# 2. El tag dispara GitHub Actions: tipos, tests y los instaladores de Windows y Linux.
# 3. Baja los instaladores y los publica en el repo público Gonzxxr/quejugamos-releases con tu sesión de gh
#    (no hace falta ningún token guardado en GitHub).
set -euo pipefail
cd "$(dirname "$0")/.."

VERSION="${1:-}"
NOTES="${2:-}"
PRIVATE_REPO=Gonzxxr/quejugamos
RELEASES_REPO=Gonzxxr/quejugamos-releases

[[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "Uso: $0 X.Y.Z [notas]" >&2; exit 1; }
[[ -z "$(git status --porcelain)" ]] || { echo "Hay cambios sin commit. Commiteá o guardalos antes de publicar." >&2; exit 1; }
[[ "$(git branch --show-current)" == "main" ]] || { echo "Publicá desde main." >&2; exit 1; }
git fetch -q origin main
[[ "$(git rev-parse HEAD)" == "$(git rev-parse origin/main)" ]] || { echo "main no está al día con origin." >&2; exit 1; }
CURRENT=$(node -p "require('./desktop/package.json').version")
if [[ "$(printf '%s\n%s\n' "$CURRENT" "$VERSION" | sort -V | tail -1)" != "$VERSION" || "$CURRENT" == "$VERSION" ]]; then
  echo "La versión nueva ($VERSION) tiene que ser mayor que la actual ($CURRENT)." >&2
  exit 1
fi
if gh release view "v$VERSION" -R "$RELEASES_REPO" >/dev/null 2>&1; then
  echo "La versión v$VERSION ya está publicada." >&2
  exit 1
fi

(cd desktop && npm version "$VERSION" --no-git-tag-version >/dev/null)
git add desktop/package.json desktop/package-lock.json
git commit -q -m "release: app de escritorio v$VERSION"
git tag "desktop-v$VERSION"
git push -q origin main "desktop-v$VERSION"
echo "Versión $VERSION empujada. Esperando los instaladores de GitHub Actions..."

RUN_ID=""
for _ in $(seq 1 30); do
  RUN_ID=$(gh run list -R "$PRIVATE_REPO" --workflow desktop-installers.yml --branch "desktop-v$VERSION" --limit 1 \
    --json databaseId --jq '.[0].databaseId // empty')
  [[ -n "$RUN_ID" ]] && break
  sleep 5
done
[[ -n "$RUN_ID" ]] || { echo "No apareció el run de GitHub Actions." >&2; exit 1; }
gh run watch "$RUN_ID" -R "$PRIVATE_REPO" --exit-status --interval 20 >/dev/null || {
  echo "Falló el armado de los instaladores: https://github.com/$PRIVATE_REPO/actions/runs/$RUN_ID" >&2
  exit 1
}

WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
gh run download "$RUN_ID" -R "$PRIVATE_REPO" -D "$WORK"
# El paquete de la Store no va al release público: lo sube el job store-publish (D-34), o a mano si falla.
mapfile -t FILES < <(find "$WORK" -type f \( -name "*$VERSION*" -o -name "latest*.yml" \) ! -name "*.appx" | sort)
STORE_DIR=desktop/dist/store
mkdir -p "$STORE_DIR"
find "$WORK" -type f -name "*.appx" -exec cp {} "$STORE_DIR/" \;
for f in "QueJugamos-Setup-$VERSION.exe" "QueJugamos-$VERSION.AppImage" latest.yml latest-linux.yml; do
  printf '%s\n' "${FILES[@]}" | grep -q "/$f$" || { echo "Falta $f en los instaladores." >&2; exit 1; }
done

gh release create "v$VERSION" "${FILES[@]}" -R "$RELEASES_REPO" --title "QuéJugamos $VERSION" \
  --notes "${NOTES:-Versión $VERSION.}"
echo
echo "Publicada: https://github.com/$RELEASES_REPO/releases/tag/v$VERSION"
echo "Las apps instaladas la bajan solas (al abrir o en hasta 4 horas)."
STORE_JOB=$(gh run view "$RUN_ID" -R "$PRIVATE_REPO" --json jobs \
  --jq '.jobs[] | select(.name == "store-publish") | .conclusion' 2>/dev/null || true)
STORE_SUBIDO=$(gh run view "$RUN_ID" -R "$PRIVATE_REPO" --log --job "$(gh run view "$RUN_ID" -R "$PRIVATE_REPO" --json jobs \
  --jq '.jobs[] | select(.name == "store-publish") | .databaseId')" 2>/dev/null | grep -c "Subiendo QueJugamos-Store" || true)
echo
if [[ "$STORE_JOB" == "success" && "$STORE_SUBIDO" -gt 0 ]]; then
  echo "Microsoft Store: paquete subido y mandado a certificación (D-34). Llega un mail cuando lo aprueben."
elif ls "$STORE_DIR"/*"$VERSION"*.appx >/dev/null 2>&1; then
  echo "Microsoft Store: NO se subió solo (job store-publish: ${STORE_JOB:-no corrió})."
  echo "Paquete: $(ls "$STORE_DIR"/*"$VERSION"*.appx)"
  echo "Subilo en Partner Center > la app > nueva presentación > Paquetes."
fi
