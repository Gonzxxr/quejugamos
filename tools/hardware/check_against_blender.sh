#!/usr/bin/env bash
# Contrasta el orden de backend/src/main/resources/hardware/gpus.csv con Blender Open Data (CC0, D-17).
# Uso: tools/hardware/check_against_blender.sh [carpeta-de-trabajo]   (baja ~100 MB la primera vez)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
WORK="${1:-$(mktemp -d)}"
mkdir -p "$WORK/data"
[[ -f "$WORK/data/opendata.zip" ]] || curl -sL -o "$WORK/data/opendata.zip" https://opendata.blender.org/snapshots/opendata-latest.zip
python3 -I "$ROOT/tools/hardware/blender_scan.py" "$WORK/data/opendata.zip" "$WORK/medians.json"
python3 -I -c "import json,sys; d=json.load(open(sys.argv[1]))['median']; open(sys.argv[2],'w').write('\n'.join(sorted({k.split('|',3)[3] for k in d})))" "$WORK/medians.json" "$WORK/names.txt"
(cd "$ROOT/backend" && ./mvnw -q compile)
cat > "$WORK/tiers.jsh" <<JSH
var m = com.gonza.quejugamos.hardware.GpuMatcher.standard();
var out = new StringBuilder();
for (String n : java.nio.file.Files.readAllLines(java.nio.file.Path.of("$WORK/names.txt"))) out.append(n).append("\t").append(m.best(java.util.List.of(n)).map(x -> String.valueOf(x.tier())).orElse("")).append("\n");
java.nio.file.Files.writeString(java.nio.file.Path.of("$WORK/tiers.tsv"), out.toString());
/exit
JSH
jshell --class-path "$ROOT/backend/target/classes" "$WORK/tiers.jsh" >/dev/null
python3 -I "$ROOT/tools/hardware/blender_compare.py" "$WORK/medians.json" "$WORK/tiers.tsv"
