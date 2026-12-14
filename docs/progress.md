# Progreso

## 13 dic 2026: sync real y login con Steam (Mes 1, hito 2)

**Hecho**
- **Sync real verificado** con la key y el Steam ID de Gonza: Steam respondió HTTP 200, 14 juegos, y pasó por todo el pipeline (cola, worker, rate limiter, Postgres): trabajo `DONE`, 14 juegos, 14 entradas de biblioteca y 14 snapshots.
- **Login con Steam (OpenID 2.0)** con el flujo del plan: `GET /api/v1/auth/steam/login` redirige a Steam; en el callback se verifica la respuesta preguntándole a Steam (`check_authentication`) y se devuelve a la app con un código de un solo uso (60 s, en Redis, atado al `state`); `POST /api/v1/auth/token` lo canjea por tokens.
- **Tokens:** JWT de acceso de 15 min (HS256, emisor `quejugamos`) y token de refresco opaco de 30 días, guardado solo como hash y rotado en cada uso. Si se presenta uno ya usado se asume robo y se revocan todos los del usuario. Migración `V2__refresh_token.sql`.
- **Redirect permitido solo** a `quejugamos://auth` o a `http://127.0.0.1:<puerto>/callback`. Cualquier otro destino responde 400 y nunca se redirige (evita el open redirect).
- **Endpoints autenticados:** `GET /api/v1/me`, `GET /api/v1/me/library`, `POST /api/v1/me/library/sync` (202 si se encola, 429 con `Retry-After` si se sincronizó hace menos de 6 h). El id de usuario sale siempre del token.
- El primer login crea el usuario y encola solo el sync de su biblioteca.
- Spring Security sin sesiones de servidor; solo `/api/v1/auth/**` y `/actuator/health` son públicos. Los beans de login existen solo en el perfil `web`.
- El manejador de errores ahora hereda de `ResponseEntityExceptionHandler`: JSON inválido o campos faltantes dan 400, no 500.

**Verificación**
- `./mvnw clean verify`: **162 tests pasando**.
- Contra el Steam real: la URL de login redirige a Steam, y una respuesta de login falsificada con firma inventada es rechazada por Steam (`is_valid:false`), por lo que el callback devuelve `error=login_failed` y no emite código.
- Los logs de la app no contienen la Steam key ni el JWT secret.

**Qué NO se verificó todavía**
- **Un login completo con una cuenta real**, que necesita que alguien inicie sesión en Steam en un navegador. Cómo probarlo: abrir `http://localhost:8080/api/v1/auth/steam/login?state=estado-de-prueba-1234567890&redirect_uri=http://127.0.0.1:53682/callback` con el backend corriendo (perfil `web`), iniciar sesión en Steam, y copiar el `code` de la URL a la que redirige (el navegador va a mostrar un error de conexión, es esperado porque no hay nada escuchando en ese puerto).
- Un **perfil privado** contra la API real (sigue verificado solo con WireMock).

**Limitaciones conocidas**
- Si el mismo Steam ID inicia sesión por primera vez dos veces a la vez, una de las dos puede fallar con un error 500 por la restricción de unicidad. Es muy improbable (hay que completar dos logins a la vez en la primera vez) y se resuelve reintentando.
- El nombre del usuario es genérico ("Jugador 2438"); falta traer el nombre real de Steam (`GetPlayerSummaries`).
- `LibrarySyncRequestService` (módulo `library`) lee el enfriamiento de `AuthProperties`. Conviene moverlo a una propiedad propia cuando haya más configuración de sincronización.

**Pendiente inmediato**
1. Probar un login real completo (ver arriba) y confirmar un perfil privado.
2. **Job de mantenimiento de particiones** de `playtime_snapshot` (rango actual hasta jun 2027).
3. Catálogo con metadatos (géneros, tags, modos, descripción) desde IGDB y Steam Store.
4. Cliente de escritorio (Electron + React): pantalla de login con el loopback `127.0.0.1` y biblioteca.
5. Traer el nombre y avatar de Steam.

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
