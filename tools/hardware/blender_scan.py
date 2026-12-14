"""Lee el volcado de Blender Open Data (CC0) y calcula la mediana por placa, version, motor y escena.
Uso: python3 -I blender_scan.py opendata.zip medians.json"""
import json, sys, zipfile, collections, statistics
zpath, out = sys.argv[1], sys.argv[2]
z = zipfile.ZipFile(zpath)
name = [n for n in z.namelist() if n.endswith('.jsonl')][0]
combos = collections.Counter()
scores = collections.defaultdict(list)   # (version_major, device_type, scene, gpu) -> [metric]
with z.open(name) as f:
    for raw in f:
        try:
            d = json.loads(raw)
        except Exception:
            continue
        for e in d.get('data', []):
            if not isinstance(e, dict):
                continue
            di = e.get('device_info', {}) or {}
            dt = di.get('device_type')
            if dt not in ('CUDA', 'OPTIX', 'HIP'):
                continue
            devs = di.get('compute_devices') or []
            gpus = [x.get('name') if isinstance(x, dict) else x for x in devs]
            gpus = [g for g in gpus if g and 'CPU' not in g and 'Intel' not in g and 'Ryzen' not in g]
            if len(gpus) != 1:
                continue
            ver = str((e.get('blender_version') or {}).get('version', ''))
            major = '.'.join(ver.split('.')[:2])
            scene = (e.get('scene') or {}).get('label')
            st = e.get('stats') or {}
            metric = st.get('samples_per_minute')
            if metric is None:
                t = st.get('render_time_no_sync') or st.get('total_render_time')
                metric = (1.0 / t) if t else None
            if not metric:
                continue
            combos[(major, dt, scene)] += 1
            scores[(major, dt, scene, gpus[0])].append(float(metric))
med = {f'{k[0]}|{k[1]}|{k[2]}|{k[3]}': (statistics.median(v), len(v)) for k, v in scores.items() if len(v) >= 3}
json.dump({'combos': [[list(k), n] for k, n in combos.most_common(40)], 'median': med}, open(out, 'w'))
print('listo', len(med))
