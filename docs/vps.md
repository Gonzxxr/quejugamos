# El VPS (D-31)

- **Hetzner Cloud**, proyecto `quejugamos`, servidor `quejugamos-vps`: CX23 (2 vCPU, 4 GB, 40 GB), Falkenstein, Ubuntu 24.04. IP `203.0.113.10`.
- **URL pública:** `https://cachyos-x8664.tail322502.ts.net:10000` (Tailscale Funnel → `127.0.0.1:8085`). El nodo de Tailscale del VPS se llama `cachyos-x8664` a propósito: es el nombre que tenía la PC y el que traen las apps instaladas. La PC ahora es `pc-gonza`.

## Día a día

**Despliegue automático (D-33):** cada push a `main` que cambie `backend/` se despliega solo cuando CI pasa (workflow "Desplegar backend"). A mano:

```
./scripts/desplegar.sh                 # compila, sube el JAR, reinicia; si no responde vuelve al anterior
./scripts/servidor.sh estado           # servicios, salud, Funnel, commit que corre, memoria
./scripts/servidor.sh logs | apagar | prender | ssh
```

`QJ_SERVIDOR` cambia el destino (por defecto `quejugamos@203.0.113.10`).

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
