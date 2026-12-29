# El VPS (D-31)

- **Hetzner Cloud**, proyecto `quejugamos`, servidor `quejugamos-vps`: CX23 (2 vCPU, 4 GB, 40 GB), Falkenstein, Ubuntu 24.04. IP en `QJ_SERVIDOR` (`.env`).
- **URL pública:** `https://cachyos-x8664.tail322502.ts.net:10000` (Tailscale Funnel → `127.0.0.1:8085`). El nodo de Tailscale del VPS se llama `cachyos-x8664` a propósito: es el nombre que tenía la PC y el que traen las apps instaladas. La PC ahora es `pc-gonza`.

## Día a día

**Despliegue automático (D-33):** cada push a `main` que cambie `backend/` se despliega solo cuando CI pasa (workflow "Desplegar backend"). A mano:

```
./scripts/desplegar.sh                 # compila, sube el JAR, reinicia; si no responde vuelve al anterior
./scripts/servidor.sh estado           # servicios, salud, Funnel, commit que corre, memoria
./scripts/servidor.sh logs | apagar | prender | ssh
```

`QJ_SERVIDOR` cambia el destino (sale de `.env`).

## Cómo está armado

- Usuario `quejugamos` (grupo `docker`, linger activado). SSH solo con clave; root entra solo con clave.
- `~/Projects/quejugamos/` tiene `docker-compose.yml` y `.env` (copia del de la PC, `chmod 600`); `backend/` está vacío y es solo el directorio de trabajo de los servicios (leen `../.env`).
- `~/.config/systemd/user/quejugamos-{web,worker}.service`: los mismos de `deploy/`. `~/.config/quejugamos/servicio.env` con `PUBLIC_BASE_URL`.
- `~/.local/share/quejugamos/`: `quejugamos.jar`, `quejugamos.anterior.jar` y `models/` (embeddings, D-29).
- Firewall `ufw`: solo el 22 entrante. Swap de 2 GB (`swappiness` 10). Zona horaria Buenos Aires. `unattended-upgrades` activo.
- Tailscale con `--operator=quejugamos` (puede manejar el Funnel sin root).

## Mover la base

`pg_restore --clean` falla con las tablas particionadas (`playtime_snapshot_*`). Para restaurar, borrar y crear la base de cero:

```
docker exec quejugamos-postgres-1 pg_dump -U quejugamos -d quejugamos -Fc > qj.dump      # origen
docker exec quejugamos-postgres-1 psql -U quejugamos -d postgres -c 'drop database quejugamos' -c 'create database quejugamos owner quejugamos'
docker exec -i quejugamos-postgres-1 pg_restore -U quejugamos -d quejugamos --no-owner < qj.dump
```

## Volver a la PC (si hiciera falta)

`./scripts/servidor.sh apagar`, copiar la base del VPS a la PC, cambiar los nombres de Tailscale al revés (`tailscale set --hostname=...` en cada uno) y en la PC `systemctl --user enable --now quejugamos-web quejugamos-worker` + `tailscale funnel --bg --https=10000 http://127.0.0.1:8085`.

## Backups (D-36)

- Todos los días a las 4: `~/.local/bin/quejugamos-backup.sh` (timer `quejugamos-backup.timer`). Últimas 7 en `~/backups`, 14 días en Drive (`QueJugamos-backups`). A mano: `systemctl --user start quejugamos-backup`.
- Ver los de Drive: `rclone ls drive:QueJugamos-backups`. Si vence o se revoca el permiso: `./scripts/autorizar-drive.sh` desde la PC (pide el ID y el secreto de la app `rclone-vps` del proyecto `quejugamos-backups` de Google Cloud; hace falta rclone en la PC).
- Restaurar: bajar el archivo (`rclone copy drive:QueJugamos-backups/<archivo> .`), y seguir "Mover la base" de arriba (borrar y crear la base, `pg_restore --no-owner`).

## Capacidad de las recomendaciones (medida el 18 dic 2026)

Prueba en el VPS contra `127.0.0.1:8085`, `GET /api/v1/me/recommendations` con el usuario 1 (15 juegos), una IP simulada por escalón en `X-Forwarded-For` para no chocar con el límite por IP (D-35). Herramienta: `oha` 1.17, borrada al terminar. Las 149 filas de `recommendation` que dejó la prueba se borraron (cascada a ítems, integrantes y aceptaciones).

| Simultáneos | Pedidos | OK | Pedidos/s | p50 | p95 | CPU |
|---|---|---|---|---|---|---|
| 1 | 20 | 100 % | 1,31 | 0,77 s | 0,91 s | 62 % |
| 2 | 40 | 100 % | 2,13 | 0,93 s | 1,16 s | 99 % |
| 4 | 40 | 100 % | 2,13 | 1,85 s | 2,56 s | 100 % |
| 8 | 40 | 100 % | 2,09 | 4,18 s | 4,64 s | 100 % |

- **Techo: ~2 recomendaciones por segundo**, limitado por CPU (2 vCPU). Cada pedido solo tarda ~0,8 s.
- Sin errores ni caídas: al saturarse, los pedidos se encolan y tardan más.
- Cuánta gente: si un usuario activo pide ~1 recomendación por minuto, ~120 usuarios pidiendo a la vez; con más, la espera crece linealmente.
- No es la carga de embeddings (están en memoria, D-29). Falta medir por etapas si el costo está en la consulta de candidatos o en el motor.
- No se probó con bibliotecas grandes ni con salas de grupo; con más juegos por persona debería ser más lento.

### Después de D-37 (catálogo en memoria), misma prueba el mismo día

| Simultáneos | Pedidos | OK | Pedidos/s | p50 | p95 |
|---|---|---|---|---|---|
| 1 | 20 | 100 % | 8,2 | 112 ms | 234 ms |
| 2 | 40 | 100 % | 16,6 | 116 ms | 164 ms |
| 4 | 40 | 100 % | 17,4 | 222 ms | 282 ms |
| 8 | 40 | 100 % | 18,6 | 429 ms | 516 ms |

- **Techo: ~17 a 18 por segundo** (antes ~2): unos 1.000 usuarios pidiendo una por minuto.
- El primer pedido después de desplegar tardó 2,6 s (carga el catálogo en memoria). Cada 5 minutos el pedido que lo recarga paga unos cientos de ms.
- Lo que queda es el motor (log: `motor 193–313 ms` con la máquina cargada). Crece con el tamaño de la biblioteca: con 275 juegos, ~480 ms en local.
- Las 141 filas de la prueba se borraron.

### Después de D-38 (elección variada sin recalcular), 18 dic

| Juegos pedidos | Simultáneos | Pedidos/s | p50 | p95 |
|---|---|---|---|---|
| 3 | 1 / 2 / 4 / 8 | 7,2 / 14,2 / 16,0 / 17,4 | 133 / 134 / 250 / 453 ms | 249 / 209 / 331 / 524 ms |
| 15 (lo que pide la app al abrir) | 1 / 2 / 4 / 8 | 7,3 / 10,1 / 12,5 / 12,6 | 136 / 180 / 303 / 654 ms | 175 / 300 / 431 / 810 ms |

- Con 3 juegos queda igual que con D-37 (ahí `pickDiverse` casi no pesaba). La mejora es para la lista larga: en local, 15 juegos de ~308 a ~108 ms y 48 de ~2,5 s a ~0,2 s (usuario 1). Con 15 no había medición previa en el VPS.
- Las 281 filas de la prueba se borraron.

## Avisos (D-44)

- **Problemas puntuales:** los manda el worker por ntfy. En `~/.config/quejugamos/servicio.env`: `ALERTS_NTFY_TOPIC` (el canal, secreto; vacío = apagados) y `ALERTS_BACKUP_MARKER` (`/home/quejugamos/backups/ultimo-en-drive`).
- **Caída total:** `quejugamos-latido.timer` corre `~/.local/bin/quejugamos-latido.sh` cada 5 minutos. Necesita `ALERTS_HEARTBEAT_URL` en el mismo archivo. En healthchecks.io: período de 5 minutos, margen de 10.
- **Entradas del Funnel:** el nombre público tiene varias IP de Tailscale y puede fallar una sola. El latido prueba todas y manda la señal si responde al menos una; las que fallan quedan en `journalctl --user -u quejugamos-latido | grep "Falla la entrada"`.
- Instalar o actualizar el script: copiar `deploy/quejugamos-latido.sh` a `~/.local/bin/` y los `.service` y `.timer` a `~/.config/systemd/user/`, `systemctl --user daemon-reload` y `systemctl --user enable --now quejugamos-latido.timer`. Probarlo: `systemctl --user start quejugamos-latido`.
- Después de cambiar `servicio.env`: `systemctl --user restart quejugamos-worker`.

## Métricas (D-45)

- **Ver el tablero:** `https://cachyos-x8664.tail322502.ts.net:3443`, solo desde un equipo de la red de Tailscale. Usuario `admin`; la contraseña está en `~/.config/quejugamos/metricas.env` del VPS (`GRAFANA_ADMIN_PASSWORD`, `chmod 600`).
- La API da sus métricas en `127.0.0.1:9101/metrics` y el worker en `127.0.0.1:9102/metrics` (`METRICS_PORT` en `deploy/quejugamos-{web,worker}.service`; vacío = apagadas).
- Prometheus (9090) y Grafana (3000) escuchan solo en `127.0.0.1`. El CD no los toca. Para instalarlos o actualizarlos: copiar `deploy/metricas/` a `~/Projects/quejugamos/deploy/` y correr ahí

```
docker compose --env-file ~/.config/quejugamos/metricas.env -f ~/Projects/quejugamos/deploy/metricas/docker-compose.yml up -d
tailscale serve --bg --https=3443 http://127.0.0.1:3000     # una sola vez; NO usar funnel con este puerto
```

- Cambiar el tablero: editar `deploy/metricas/generar-tablero.py`, correrlo y volver a copiar la carpeta. Grafana lo toma solo.
- Apagarlas no afecta a la app: el mismo `docker compose` con `stop`.
