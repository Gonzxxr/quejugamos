# Arquitectura de QuéJugamos

Estado: propuesta v1 (13 dic 2026). Las decisiones puntuales y su justificación están en `decisiones.md`.

## 1. Qué es

App de **escritorio** para descubrir qué jugar, solo o en grupo. El modo grupo cruza bibliotecas, horas jugadas, hardware y presupuesto de todos los integrantes, y devuelve 3 juegos con el porqué de cada uno.

Alcance inicial: **solo Steam**, **una sola región (Argentina)**, con precio en USD y precio final estimado en pesos con impuestos. El diseño deja abiertas otras plataformas y la integración con Spotify, pero no se implementan todavía.

## 2. Dónde está la carga real

Servir una recomendación es barato: es una consulta sobre datos ya guardados. Lo costoso es **mover datos desde terceros con límites duros**:

| Fuente | Límite | Consecuencia |
|---|---|---|
| Steam Web API | ~100k pedidos/día por key | una biblioteca = 1 pedido; hay que priorizar qué refrescar |
| Steam Store (`appdetails`) | ~200 pedidos / 5 min, no documentado | el catálogo se carga de a poco, en segundo plano |
| IGDB | 4 pedidos/s | el catálogo completo tarda horas |
| Precios | cambian seguido | se refrescan por prioridad, no todos por igual |

Por eso el diseño gira alrededor de la **ingesta**: colas, rate limiters compartidos, refresco por obsolescencia y datos precalculados para que la lectura nunca dependa de un tercero.

## 3. Vista general

```
┌────────────────────────┐
│  App de escritorio     │  UI web dentro de Electron
│  - UI                  │  Detecta hardware local
│  - Login Steam (deep   │  Habla solo con la API propia
│    link)               │
└───────────┬────────────┘
            │ HTTPS (REST + SSE para salas)
┌───────────▼────────────┐        ┌──────────────────────────┐
│  web (Spring Boot)     │        │  worker (mismo JAR,      │
│  - identidad           │        │  perfil "worker")        │
│  - grupos / salas      │        │  - sincroniza Steam      │
│  - recomendación       │        │  - carga catálogo        │
│  - API REST            │        │  - refresca precios      │
└──────┬───────────┬─────┘        │  - calcula perfiles      │
       │           │              └────┬──────────┬──────────┘
       │           │                   │          │
┌──────▼───┐  ┌────▼─────┐      ┌──────▼───┐  ┌───▼────────────┐
│ Postgres │  │  Redis   │◄─────┤ rate     │  │ APIs externas  │
│ (verdad) │  │ caché,   │      │ limiters │  │ Steam, IGDB,   │
│ + cola   │  │ sesiones,│      └──────────┘  │ GamerPower,    │
│ + pgvec. │  │ salas    │                    │ FreeToGame     │
└──────────┘  └──────────┘                    └────────────────┘
```

**Regla de oro (no negociable):** `web` y el recomendador **nunca** llaman a APIs externas en vivo. Todo lo que muestran sale de Postgres, escrito antes por el `worker`.

Un solo código base, dos procesos. Cada módulo se habla con los demás por interfaces de servicio, no por repositorios ajenos.

## 4. Módulos

| Módulo | Responsabilidad |
|---|---|
| `identity` | usuarios, sesiones, cuentas vinculadas (`linked_account`), login con Steam |
| `catalog` | juegos, géneros, etiquetas, modos multijugador, descripciones, requisitos, gratis |
| `library` | qué juegos tiene cada usuario y cuántas horas, snapshots de horas |
| `social` | amistades de Steam y "con quién jugó" (ver sección 7) |
| `pricing` | precios actuales e históricos, ofertas y regalos activos |
| `groups` | salas, invitaciones, integrantes, restricciones del grupo |
| `recommendation` | filtros, puntaje, combinación de grupo, explicaciones |
| `ingestion` | cola de trabajos, rate limiters, clientes de APIs externas (interfaces propias) |
| `analytics` | derivados: perfil de gustos, similitud entre juegos, embeddings (mes 4 en adelante) |

Cada API externa va detrás de una interfaz propia (`LibrarySource`, `CatalogSource`, `PriceSource`). Steam es la primera implementación; agregar otra plataforma es sumar una implementación, no reescribir.

## 5. Cliente de escritorio

- **UI:** **React** (TypeScript, Vite) corriendo dentro de **Electron** (ver `decisiones.md`, D-02).
- **Ventaja que no tiene una web:** puede **detectar el hardware real** (CPU, GPU, RAM) y, a futuro, los juegos instalados. Eso alimenta el filtro de hardware sin que el usuario cargue nada a mano.
- **Código:** `desktop/` (electron-vite). Tres partes: `src/main` (proceso principal, Node), `src/preload` (puente) y `src/renderer` (React). Contrato entre ventana y proceso principal en `src/shared/api.ts`.
- **Seguridad (D-13):** la ventana corre aislada (`contextIsolation`, `sandbox`, sin Node, CSP estricta, sin navegación ni ventanas nuevas) y **nunca ve tokens**: solo puede llamar a una lista cerrada de funciones (`session`, `login`, `library`, `recommendations`...). Los pedidos HTTP salen del proceso principal.
- **Login con Steam (loopback, RFC 8252):**
  1. La app levanta un servidor solo en `127.0.0.1`, en un puerto al azar, y genera un `state` de 32 bytes.
  2. Abre el navegador del sistema en `/auth/steam/login?state=...&redirect_uri=http://127.0.0.1:<puerto>/callback`.
  3. Steam autentica por OpenID y vuelve al backend, que verifica y redirige al loopback con un código de un solo uso.
  4. La app comprueba el `state` (ignora pedidos con otro) y canjea el código por los tokens.
  La app nunca ve contraseñas. El deep link `quejugamos://auth` queda aceptado por el backend para más adelante.
- **Sesión:** token de acceso solo en memoria; token de refresco cifrado con `safeStorage` (llavero del sistema). Si no hay llavero real (`basic_text` en Linux), no se guarda y hay que entrar cada vez. La renovación es única aunque haya pedidos concurrentes, porque el backend rota el refresh y toma uno reusado como robo.
- **Diseño (D-24, "Club"):** negro azulado, lima eléctrico como único color de marca, Bricolage Grotesque + Geist empaquetadas, esquinas amplias y pastillas; resortes con `motion`. Tokens en `src/renderer/src/styles/tokens.css`; resortes en `lib/motion.ts`. El ícono se genera con `tools/icon/`.
- **Tiempo real en salas:** Server-Sent Events para empujar cambios (alguien entró, votos, resultado). Se pasa a WebSocket solo si hace falta comunicación bidireccional frecuente.
- **Actualizaciones:** autoactualización de la app desde el primer release, para no quedar con clientes viejos hablando con una API nueva. La API se versiona (`/api/v1`).

## 6. Modelo de datos (v1)

Convenciones: claves `bigint` generadas, `timestamptz` siempre en UTC, borrado lógico solo donde haga falta.

**Identidad**
- `app_user(id, display_name, created_at)`
- `linked_account(id, user_id, provider, external_id, profile_visibility, last_synced_at, sync_status)`  
  `provider` = `STEAM` hoy; `SPOTIFY`, `EPIC`, etc. mañana. Único por `(provider, external_id)`.

**Catálogo** (global, compartido por todos los usuarios)
- `game(id, name, short_description, description, release_date, is_free, cover_url, updated_at)`
- `game_external_id(game_id, provider, external_id)`  
  une un mismo juego entre Steam, IGDB y otras plataformas.
- `genre`, `tag`, `game_genre`, `game_tag`
- `game` lleva además `kind` (GAME, DLC, DEMO, SOFTWARE...), `early_access`, `metacritic_score`, `enrichment_status` (PENDING / ENRICHED / UNAVAILABLE) y `enriched_at`.
- `game_mode(game_id, singleplayer, multiplayer, coop, coop_online, coop_local, pvp, pvp_online, pvp_local, max_players)`  
  derivado de las categorías de la tienda. Los flags `*_online` y `*_local` solo se marcan si la tienda lo dice explícitamente. `max_players` queda nulo: Steam no lo informa.
- `game_requirements(game_id, min_ram_mb, min_storage_mb, min_cpu_text, min_gpu_text, min_os_text, raw_minimum, raw_recommended)`  
  se extrae lo que se puede (RAM y disco en MB) y se guarda el texto limpio. Los puntajes comparables de CPU y GPU necesitan una base de benchmarks (pendiente).

**Biblioteca**
- `library_entry(user_id, game_id, playtime_minutes, playtime_2weeks_minutes, last_played_at, updated_at)`  
  estado actual, una fila por usuario y juego.
- `playtime_snapshot(user_id, game_id, taken_on, playtime_minutes)`  
  **particionada por mes.** Es la tabla que más crece. Se guarda un snapshot por día solo si cambió.

**Social**
- `friendship(user_id, friend_user_id, source)`

**Precios**
- `price_current(game_id, region, base_usd_cents, discount_percent, updated_at)`  
  el precio que informa Steam, en USD. Es el dato crudo.
- `price_history(game_id, region, base_usd_cents, discount_percent, observed_at)`  
  particionada por mes. `region` ya es columna para poder expandir sin migrar.
- `fx_rate(source, pair, rate, observed_at)`  
  cotización del dólar usada para estimar el precio en pesos.
- `tax_rule(region, jurisdiction, name, rate, applies_from, applies_to)`  
  impuestos como datos con vigencia, porque cambian. `jurisdiction` permite el IIBB por provincia (`AR` para IVA, `AR-B` para Buenos Aires). Vigente (verificado el 14 dic 2026 contra un pago real): solo IVA 21%, sobre el dólar oficial (D-04).
- El **precio final en ARS no se guarda como dato propio**: se calcula al leer con `base_usd × fx_rate × (1 + Σ tax_rule vigentes)`. Así un cambio de impuestos corrige todos los precios sin migrar nada. Si la consulta pesa, se cachea en Redis.
- `giveaway(id, game_id, source, url, ends_at)`  
  regalos activos (GamerPower).

**Grupos**
- `room(id, owner_id, code, status, free_only, created_at, expires_at)`: código de 6 caracteres sin ambiguos, vence a las 24 h.
- `room_member(room_id, user_id, joined_at)`: máximo 8. El presupuesto y el hardware se suman cuando existan precios y la app de escritorio.
- `hardware_profile(id, user_id, cpu_score, gpu_score, ram_mb, detected_at)`
- `recommendation(id, requested_by, room_id, mode, created_at)`, `recommendation_member` y `recommendation_item(recommendation_id, rank, game_id, score, reasons jsonb, accepted_at)`: registro de cada recomendación, solo o en grupo, para medir la métrica principal.

**Derivados** (los escribe solo el `worker`)
- `game_popularity(game_id, owners)`: vista materializada con cuántos usuarios tienen cada juego. La refresca el mantenimiento cada 6 h. Evita recorrer toda `library_entry` en cada recomendación.
- `user_taste_profile(user_id, genre_weights_json, tag_weights_json, updated_at)`: por ahora el perfil se calcula al pedir la recomendación (son unos cientos de filas por usuario); se materializa si las mediciones lo piden.
- `game_embedding(game_id, model, text_hash, embedding real[])` (D-29: modelo local, comparación en memoria, sin pgvector)

**Ingesta**
- `sync_job(id, type, subject_id, priority, status, attempts, run_after, locked_by, locked_until, last_error)`  
  la cola. Índice parcial sobre los pendientes.
- `outbox_event(id, type, payload_json, created_at, published_at)`  
  patrón outbox: el evento se escribe en la misma transacción que el cambio de datos.

## 7. "Con quién lo jugó"

Steam no expone partidas compartidas. Lo que sí se puede saber:
- Qué amigos tienen el mismo juego y cuántas horas tiene cada uno (biblioteca y lista de amigos públicas).
- Cuánto cambió su tiempo jugado entre snapshots (por eso existe `playtime_snapshot`).

Con eso se calcula una **afinidad por juego entre amigos**: cuántos de tus amigos lo juegan, con cuántas horas y qué tan reciente. Es una señal para el recomendador ("tres de tus amigos le dedicaron más de 40 horas"), no una afirmación de que jugaron juntos. La interfaz tiene que decirlo así.

Requiere que las bibliotecas y la lista de amigos sean públicas. Si no lo son, se marca en `linked_account.profile_visibility` y la app le explica al usuario cómo abrir su perfil.

## 8. Pipeline de ingesta

1. **Eventos que disparan trabajo:** un usuario se loguea, entra a una sala, o el job nocturno detecta una biblioteca vieja.
2. **Cola `sync_job`:** el trabajo se inserta con prioridad (1 = usuario esperando, 5 = refresco de fondo).
3. **Workers** toman trabajos con `SELECT ... FOR UPDATE SKIP LOCKED`, así varios workers no se pisan.
4. **Rate limiter por proveedor** (token bucket en Redis, compartido entre todos los workers). Si no hay cupo, el trabajo se reprograma con `run_after`.
5. **Reintentos** con backoff exponencial; después de N fallos el trabajo queda en `FAILED` y se ve en una vista de estado.
6. **Resultado:** se escribe en Postgres y se emite un `outbox_event` (por ejemplo `LibrarySynced`), que dispara el recálculo del perfil de gustos.

**Política de refresco por obsolescencia:**
- Biblioteca de un usuario activo: al abrir la app si pasaron más de 6 h, y como mucho cada 6 h.
- Biblioteca de un usuario inactivo: no se refresca.
- Catálogo: lo nuevo se carga con prioridad baja; los juegos que aparecen en bibliotecas reales se cargan primero.
- Precios: los juegos que están en alguna sala o biblioteca activa se refrescan más seguido.

## 9. Recomendación

**Nivel 1 (MVP), implementado el 14 dic 2026** (detalle de fórmulas en `RecommendationEngine` y en `decisiones.md` D-10):
1. **Candidatos en SQL:** juegos con modo multijugador compatible con la cantidad de integrantes, que corran con el hardware del más débil y que entren en el presupuesto (o sean gratis si `free_only`). Resultado: unos cientos de juegos.
2. **Puntaje por integrante:** afinidad del juego con su `user_taste_profile`, ponderada por horas jugadas.
3. **Combinación de grupo:** el puntaje del grupo penaliza al que menos lo disfrutaría (promedio ponderado por el mínimo).
4. **Selección:** 3 juegos de géneros distintos.
5. **Explicación:** razones estructuradas (`reasons_json`) armadas con reglas. Un LLM solo redacta, nunca decide.

El resultado se cachea en Redis por sala y se invalida si cambia la composición o las restricciones.

**Nivel 2 (meses 3-4):** embeddings con un modelo local para similitud entre juegos (hecho, D-29), y explicaciones más ricas.
**Nivel 3 (meses 5-6):** ajuste de pesos con el feedback "¿les gustó?" y filtrado colaborativo.

**Métrica principal:** de las recomendaciones aceptadas, cuántas terminan con más de 2 horas jugadas. Para medirla hay que guardar desde el día uno qué se recomendó, qué se aceptó y las horas posteriores (`room_recommendation` + `playtime_snapshot`).

## 10. Escalabilidad

**Qué se hace desde el principio** (es barato y difícil de arreglar después):
- API sin estado: la sesión vive en Redis/JWT, así se pueden agregar instancias de `web`.
- `web` y `worker` como procesos separados.
- Tablas de series temporales particionadas por mes desde la primera migración.
- Región y proveedor como columnas, no como supuestos.
- Colas con idempotencia: un trabajo repetido no rompe nada.

**Qué se deja para cuando haga falta:**

| Si pasa esto... | ...se hace esto |
|---|---|
| Postgres lee lento | réplicas de lectura, revisar índices y consultas |
| Muchos workers compiten por la cola | subir a una cola dedicada (Redis Streams o RabbitMQ) |
| Hay varios consumidores independientes de los mismos eventos, o hay que reprocesar historial de eventos | **Kafka** |
| Un módulo necesita escalar distinto del resto | extraerlo como servicio |
| La búsqueda por texto se queda corta | OpenSearch o `pg_trgm`/full text de Postgres primero |

**Sobre Kafka:** hoy no lo necesitamos. El volumen de eventos es de miles por hora, no de miles por segundo, y Postgres con `SKIP LOCKED` más el patrón outbox lo resuelve con una pieza menos para operar. Como los eventos pasan por `outbox_event`, **migrar a Kafka después es cambiar quién publica, no reescribir la lógica**. Esa es la razón de usar outbox desde el principio.

## 11. Seguridad y privacidad

- Tokens de sesión de vida corta, con refresh. Nada de secretos en la app de escritorio.
- Las API keys (Steam, IGDB) viven solo en el backend, por variables de entorno.
- Los tokens de terceros que guardemos (Spotify a futuro) van **cifrados en la base**.
- Solo se lee información pública de Steam; si el perfil es privado se respeta.
- El usuario puede borrar su cuenta y todos sus datos.
- Revisar los términos de uso comercial de IGDB, Steam y GamerPower antes de cobrar.

## 12. Observabilidad

- Actuator + métricas de Micrometer: cola (pendientes, fallidos, edad del más viejo), cupo restante por proveedor, latencia de recomendación.
- Logs estructurados; nunca se loguean secretos.
- Vista de estado interna con la salud de los jobs.

## 13. Futuro: Spotify

Idea: el usuario conecta Spotify y recibe música según lo que escucha y lo que el juego pide.

- Se modela con el mismo `linked_account(provider = SPOTIFY)`, así que la identidad ya está preparada.
- Spotify cerró los endpoints de recomendaciones y de características de audio para apps nuevas (nov 2024). El análisis tendría que hacerse con un modelo propio: describir cada juego con rasgos de "ambiente" (ritmo, intensidad, necesidad de concentración) y mapearlo a rasgos de las canciones.
- No se toca hasta terminar el plan de 6 meses.

## 14. Qué entra en el Mes 1 (15 dic a 15 ene)

Meta: tener cargadas mi biblioteca de Steam y la de 3 amigos.

1. Esqueleto Spring Boot + Docker Compose (Postgres, Redis), Flyway con el modelo mínimo.
2. Login con Steam (OpenID) y `linked_account`.
3. Cliente Steam detrás de `LibrarySource` + rate limiter.
4. Cola `sync_job` y primer worker que baja la biblioteca.
5. Carga mínima de catálogo para los juegos que aparecen en esas bibliotecas.
6. Vista simple para ver las bibliotecas cargadas (todavía sin la app de escritorio completa).

Lo que **no** entra: recomendador, salas, precios, hardware, Spotify.
