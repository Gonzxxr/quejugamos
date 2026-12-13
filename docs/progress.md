# Progreso

## 13 dic 2026: esqueleto del backend (Mes 1, hito 1)

**Hecho**
- Proyecto Maven en `backend/` (Java 21, Spring Boot 3.5.16). Paquete `com.gonza.quejugamos` con los módulos `identity`, `catalog`, `library`, `ingestion` y `common`.
- `docker-compose.yml` con Postgres 16 y Redis 7. Puertos del host: **5434** (Postgres) y **6380** (Redis), porque 5432 y 5433 los usan otros proyectos locales.
- Migración Flyway `V1__initial_schema.sql`: identidad, catálogo, biblioteca, cola `sync_job` y `playtime_snapshot` particionada por mes (dic 2026 a jun 2027, más partición `DEFAULT`).
- Dos perfiles del mismo JAR: `web` (por defecto) y `worker` (sin servidor HTTP, con el polling de la cola).
- `SteamLibrarySource` detrás de la interfaz `LibrarySource`. Un perfil privado se detecta porque Steam responde `{"response":{}}` sin `game_count`.
- `RedisProviderRateLimiter`: token bucket atómico en Redis (script Lua, usa el reloj de Redis). Steam: ráfaga de 5, 1 por segundo.
- `SyncJobQueue` sobre Postgres: `SKIP LOCKED`, prioridades, backoff exponencial, recuperación de trabajos de workers caídos y deduplicación de trabajos activos.
- `LibrarySyncService`: crea en el catálogo los juegos que faltan, actualiza la biblioteca y guarda un snapshot de horas solo si cambió.
- `.env.example` con todas las variables; `.env` está en `.gitignore`.

**Verificación**
- `./mvnw clean verify`: **52 tests pasando** (Testcontainers con Postgres y Redis reales, WireMock para Steam).
- Se probó que la app arranca contra el Compose con ambos perfiles: `/actuator/health` responde `UP` en `web` y el `worker` queda corriendo.
- Un test encontró un bug real: un trabajo con tipo desconocido se reintentaba en vez de fallar. Corregido.

**Qué NO se verificó todavía**
- Nada contra la API real de Steam: falta la key. La detección de perfil privado (`{"response":{}}`) está basada en el comportamiento documentado y en tests con WireMock, no en una respuesta real. Hay que confirmarla con el primer sync real, incluyendo una cuenta privada.

**Pendiente inmediato**
1. Conseguir la Steam Web API key (https://steamcommunity.com/dev/apikey), ponerla en `.env` como `STEAM_API_KEY` y hacer el primer sync real con la cuenta de Gonza.
2. Login con Steam (OpenID + deep link): segundo hito del Mes 1.
3. **Job de mantenimiento de particiones.** Las particiones de `playtime_snapshot` llegan hasta jun 2027. Si falta una, los datos van a la partición `DEFAULT`, y después no se puede crear la partición de ese mes sin mover esas filas. Hay que crear las particiones con anticipación (un job mensual) antes de que termine el rango.
4. Cargar el catálogo completo con metadatos (géneros, tags, modos, descripción) desde IGDB y Steam Store; hoy solo se crea el nombre del juego.
5. Una forma de encolar la sincronización (endpoint o comando), porque hoy solo se encola desde código y desde tests.

**Cómo correrlo**
```
cp .env.example .env            # y completar DB_PASSWORD
docker compose up -d
cd backend
./mvnw clean verify             # build + tests (necesita Docker)
./mvnw spring-boot:run -Dspring-boot.run.profiles=web
./mvnw spring-boot:run -Dspring-boot.run.profiles=worker
```
