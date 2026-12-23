#!/usr/bin/env python3
"""Arma grafana/tableros/quejugamos.json. Es mas facil de leer y cambiar que el JSON de Grafana a mano.

Uso: python3 deploy/metricas/generar-tablero.py
"""
import json
import pathlib

# Un color fijo por cosa (no por orden), validados para fondo oscuro y daltonismo.
AZUL, NARANJA, AGUA, AMARILLO, MAGENTA, VERDE, VIOLETA = (
    "#338ced", "#e76624", "#00a888", "#d28e05", "#e24d8b", "#0aac23", "#9887ef")
ROJO = "#eb6263"
DS = {"type": "prometheus", "uid": "prometheus"}

paneles = []
fila = {"y": 0, "x": 0, "alto": 0}


def ubicar(ancho, alto):
    if fila["x"] + ancho > 24:
        fila["y"] += fila["alto"]
        fila["x"] = fila["alto"] = 0
    pos = {"x": fila["x"], "y": fila["y"], "w": ancho, "h": alto}
    fila["x"] += ancho
    fila["alto"] = max(fila["alto"], alto)
    return pos


def panel(tipo, titulo, consultas, ancho, alto, unidad, descripcion, opciones, campos, colores=None):
    overrides = [{"matcher": {"id": "byName", "options": nombre},
                  "properties": [{"id": "color", "value": {"mode": "fixed", "fixedColor": color}}]}
                 for nombre, color in (colores or {}).items()]
    paneles.append({
        "id": len(paneles) + 1, "type": tipo, "title": titulo, "description": descripcion, "datasource": DS,
        "gridPos": ubicar(ancho, alto), "options": opciones,
        "fieldConfig": {"defaults": {"unit": unidad, **campos}, "overrides": overrides},
        "targets": [{"refId": chr(65 + i), "datasource": DS, "expr": expr, "legendFormat": leyenda}
                    for i, (expr, leyenda) in enumerate(consultas)],
    })


def seccion(titulo):
    fila["y"] += fila["alto"]
    fila["x"] = fila["alto"] = 0
    paneles.append({"id": len(paneles) + 1, "type": "row", "title": titulo, "collapsed": False, "panels": [],
                    "gridPos": {"x": 0, "y": fila["y"], "w": 24, "h": 1}})
    fila["y"] += 1


def numero(titulo, expr, unidad, descripcion, umbrales=None, mapeo=None, decimales=None):
    """umbrales: [(desde, color)]; sin umbrales va en color neutro."""
    pasos = [{"value": None, "color": "text"}] if not umbrales else [
        {"value": desde, "color": color} for desde, color in umbrales]
    campos = {"thresholds": {"mode": "absolute", "steps": pasos}, "color": {"mode": "thresholds"},
              "noValue": "sin datos"}
    if mapeo:
        campos["mappings"] = mapeo
    if decimales is not None:
        campos["decimals"] = decimales
    panel("stat", titulo, [(expr, "")], 4, 4, unidad, descripcion,
          {"reduceOptions": {"calcs": ["lastNotNull"]}, "colorMode": "value", "graphMode": "none",
           "textMode": "value"}, campos)


def lineas(titulo, consultas, unidad, descripcion, colores=None, ancho=12, apilado=False, maximo=None):
    campos = {"min": 0, "custom": {
        "lineWidth": 2, "fillOpacity": 60 if apilado else 0, "showPoints": "never", "spanNulls": 60000,
        "stacking": {"mode": "normal" if apilado else "none"}}, "color": {"mode": "palette-classic"}}
    if maximo is not None:
        campos["max"] = maximo
    panel("timeseries", titulo, consultas, ancho, 8, unidad, descripcion,
          {"legend": {"displayMode": "list", "placement": "bottom", "showLegend": len(consultas) > 1 or "{{" in consultas[0][1]},
           "tooltip": {"mode": "multi", "sort": "desc"}}, campos, colores)


# La senal de vida pega cada 5 minutos a /actuator/health: no es gente usando la app.
API = 'job="api",uri!~"/actuator.*"'
V = "$__rate_interval"
HORA = "[1h]"

numero("API", 'up{job="api"}', "none", "Si Prometheus puede leer las métricas de la API.",
       [(None, ROJO), (1, VERDE)], [{"type": "value", "options": {
           "0": {"text": "✕ Caída"}, "1": {"text": "✓ Anda"}}}])
numero("Worker", 'up{job="worker"}', "none", "Si Prometheus puede leer las métricas del worker.",
       [(None, ROJO), (1, VERDE)], [{"type": "value", "options": {
           "0": {"text": "✕ Caído"}, "1": {"text": "✓ Anda"}}}])
numero("Pedidos (1 hora)", f"sum(increase(http_server_requests_seconds_count{{{API}}}{HORA}))", "short",
       "Pedidos a la API sin contar los chequeos de salud.", decimales=0)
numero("Errores (1 hora)",
       f'sum(increase(http_server_requests_seconds_count{{{API},status=~"5.."}}{HORA})) or vector(0)', "short",
       "Respuestas 5xx: fallas nuestras.", [(None, VERDE), (0.5, ROJO)], decimales=0)
numero("Trabajos en la cola", 'sum(quejugamos_queue_jobs{status="pending"})', "short",
       "Pendientes de todos los tipos.", decimales=0)
numero("Juegos cargados", "quejugamos_catalog_games", "locale", "Filas de la tabla de juegos.", decimales=0)

seccion("API")
lineas("Pedidos por minuto, según cómo terminaron",
       [(f'60 * sum(rate(http_server_requests_seconds_count{{{API},status=~"[23].."}}[{V}])) or vector(0)', "bien"),
        (f'60 * sum(rate(http_server_requests_seconds_count{{{API},status=~"4.."}}[{V}])) or vector(0)', "rechazados (4xx)"),
        (f'60 * sum(rate(http_server_requests_seconds_count{{{API},status=~"5.."}}[{V}])) or vector(0)', "errores (5xx)")],
       "short", "Los 4xx son pedidos que rechazamos (sin sesión, límite por IP); los 5xx son fallas nuestras.",
       {"bien": AZUL, "rechazados (4xx)": VIOLETA, "errores (5xx)": ROJO})
lineas("Cuánto tarda la API",
       [(f"histogram_quantile({q}, sum by (le) (rate(http_server_requests_seconds_bucket{{{API}}}[5m])))", n)
        for q, n in ((0.5, "la mitad tarda menos de"), (0.95, "el 95% tarda menos de"))],
       "s", "Percentiles 50 y 95 de los últimos 5 minutos. Sin pedidos no hay línea.",
       {"la mitad tarda menos de": AZUL, "el 95% tarda menos de": NARANJA})
lineas("En qué se va el tiempo de una recomendación",
       [("sum by (stage) (rate(quejugamos_recommendation_stage_seconds_sum[5m])) / "
         "sum by (stage) (rate(quejugamos_recommendation_stage_seconds_count[5m]))", "{{stage}}")],
       "s", "Promedio por etapa, apilado: la altura es el total. Las mismas etapas que figuran en el log.",
       {"motor": AZUL, "candidatos": NARANJA, "vectores": AGUA, "empuje": AMARILLO, "jugadores": MAGENTA,
        "guardar": VERDE, "respuesta": VIOLETA}, apilado=True)
lineas("Los 5 endpoints más lentos",
       [(f"topk(5, sum by (method, uri) (rate(http_server_requests_seconds_sum{{{API}}}[5m])) / "
         f"sum by (method, uri) (rate(http_server_requests_seconds_count{{{API}}}[5m]) > 0))", "{{method}} {{uri}}")],
       "s", "Promedio de los últimos 5 minutos.")

seccion("Sincronización (worker)")
TIPOS = {"LIBRARY_SYNC": AZUL, "CATALOG_ENRICH": NARANJA, "GAME_TAGS": AGUA, "CATALOG_SEED": AMARILLO}
lineas("Trabajos pendientes", [('quejugamos_queue_jobs{status="pending"}', "{{type}}")], "short",
       "LIBRARY_SYNC es gente esperando su biblioteca: tiene que estar casi siempre en cero.", TIPOS)
lineas("Hace cuánto espera el más viejo", [("quejugamos_queue_oldest_seconds", "{{type}}")], "s",
       "Desde que se encoló, contando los reintentos.", TIPOS)
lineas("Trabajos por hora, según cómo terminaron",
       [(f'sum(increase(quejugamos_jobs_seconds_count{{outcome="{o}"}}{HORA})) or vector(0)', n)
        for o, n in (("done", "hechos"), ("retried", "a reintentar"), ("rate_limited", "sin cupo"), ("failed", "fallidos"))],
       "short", "Sin cupo: se llegó al límite de pedidos del proveedor y se posterga. No es una falla.",
       {"hechos": AZUL, "a reintentar": AGUA, "sin cupo": VIOLETA, "fallidos": ROJO})
PROV = {"steam": AZUL, "steam-store": NARANJA, "steamspy": AGUA, "dolarapi": AMARILLO}
lineas("Pedidos fallidos a cada API externa",
       [('sum by (provider) (increase(quejugamos_external_calls_seconds_count{outcome!="ok"}[1h])) / '
         "(sum by (provider) (increase(quejugamos_external_calls_seconds_count[1h])) > 0) "
         "or 0 * (sum by (provider) (increase(quejugamos_external_calls_seconds_count[1h])) > 0)", "{{provider}}")],
       "percentunit", "Parte de los pedidos de la última hora que fallaron. Cuenta los 200 con un texto de error de SteamSpy.",
       PROV, maximo=1)
lineas("Cuánto tarda cada API externa",
       [("sum by (provider) (rate(quejugamos_external_calls_seconds_sum[5m])) / "
         "(sum by (provider) (rate(quejugamos_external_calls_seconds_count[5m])) > 0)", "{{provider}}")],
       "s", "Promedio de los últimos 5 minutos.", PROV)

PROC = {"api": AZUL, "worker": NARANJA}
lineas("Conexiones a la base en uso", [("hikaricp_connections_active", "{{job}}")], "short",
       "De 10 por proceso. Pegado a 10, los pedidos esperan una conexión.", PROC, maximo=10)

seccion("Servidor")
lineas("Memoria de Java", [('sum by (job) (jvm_memory_used_bytes{area="heap"})', "{{job}}")], "bytes",
       "Heap en uso. Los dientes de sierra son normales: es el recolector limpiando.", PROC, ancho=8)
lineas("Procesador", [("process_cpu_usage", "{{job}}"), ('system_cpu_usage{job="worker"}', "todo el servidor")],
       "percentunit", "1 = todos los núcleos ocupados.", {**PROC, "todo el servidor": AGUA}, ancho=8, maximo=1)
lineas("Disco libre", [('disk_free_bytes{job="worker"}', "libre")], "bytes",
       "Del disco donde corre la app.", {"libre": AZUL}, ancho=8)

tablero = {
    "uid": "quejugamos", "title": "QuéJugamos", "tags": ["quejugamos"], "timezone": "browser",
    "schemaVersion": 39, "editable": False, "graphTooltip": 1, "refresh": "30s",
    "time": {"from": "now-6h", "to": "now"}, "panels": paneles,
}
destino = pathlib.Path(__file__).parent / "grafana/tableros/quejugamos.json"
destino.write_text(json.dumps(tablero, ensure_ascii=False, indent=2) + "\n")
print(f"{destino}: {len(paneles)} paneles")
