"""Compara los niveles de la tabla con Blender Open Data (correlacion de Spearman por fabricante y motor).
Uso: python3 -I blender_compare.py medians.json tiers.tsv"""
import json, sys

med = json.load(open(sys.argv[1]))['median']
tier = {}
for line in open(sys.argv[2]).read().splitlines():
    name, _, t = line.partition('\t')
    if t:
        tier[name] = int(t)


def rank(v):
    order = sorted(range(len(v)), key=lambda i: v[i])
    r = [0.0] * len(v)
    i = 0
    while i < len(order):
        j = i
        while j + 1 < len(order) and v[order[j + 1]] == v[order[i]]:
            j += 1
        for k in range(i, j + 1):
            r[order[k]] = (i + j) / 2
        i = j + 1
    return r


def spearman(a, b):
    ra, rb = rank(a), rank(b)
    n = len(a)
    ma, mb = sum(ra) / n, sum(rb) / n
    cov = sum((x - ma) * (y - mb) for x, y in zip(ra, rb))
    return cov / ((sum((x - ma) ** 2 for x in ra) ** .5) * (sum((y - mb) ** 2 for y in rb) ** .5))


# CUDA para NVIDIA y HIP para AMD; OptiX favorece a las RTX (nucleos de ray tracing) y se muestra aparte.
for combo in ['3.1|CUDA|monster', '4.5|HIP|monster', '4.5|OPTIX|monster']:
    rows = [(tier[k.split('|', 3)[3]], v[0]) for k, v in med.items()
            if k.startswith(combo + '|') and k.split('|', 3)[3] in tier]
    total = sum(1 for k in med if k.startswith(combo + '|'))
    print(f"{combo}: {len(rows)} de {total} placas reconocidas, Spearman {spearman([r[0] for r in rows], [r[1] for r in rows]):.2f}")
