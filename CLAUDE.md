# QuéJugamos (nombre de trabajo)

App para descubrir qué jugar, solo o en grupo con amigos. El diferencial es el modo grupo: cruza las bibliotecas de Steam, las horas jugadas, el hardware y el presupuesto de todos (incluido "solo gratis") y devuelve 3 juegos con el porqué de cada uno.

Proyecto principal de Gonza durante 6 meses (dic 2026 a jun 2027). Hablar en español rioplatense.

## Estado actual

- Fase: Mes 1, Fundaciones (15 dic a 15 ene).
- Meta del mes: tener cargadas mi biblioteca de Steam y la de 3 amigos.
- Plan completo: ver `docs/plan.md` (exportado del doc "Plan de 6 meses: app para descubrir juegos"; todavía no está en el repo).
- Arquitectura: `docs/arquitectura.md`. Decisiones y su motivo: `docs/decisiones.md`. Mantenerlos al día cuando algo cambie.
- Alcance inicial: solo Steam y una sola región (Argentina); el modelo queda abierto a más plataformas.
- Precios: Steam ya maneja todo en USD (no hay ARS). Se guarda el precio base en USD y el ARS con impuestos se calcula (`USD × dólar × (1 + impuestos vigentes)`), con impuestos como datos en `tax_rule`. Steamcito e Impuestito son extensiones de navegador: solo sirven para verificar, no como fuente (D-04). Verificado con un pago real (14 dic 2026): `USD × dólar oficial × 1,21` (solo IVA 21%, sin Ganancias ni IIBB). El ARS igual se muestra como estimación.

## Stack

- Backend: Java (LTS) + Spring Boot, Spring Security, Spring Data JPA.
- Base de datos: PostgreSQL. Migraciones con Flyway. Los embeddings (D-29) se guardan como `REAL[]` y se comparan en memoria; sin pgvector.
- Caché: Redis (sesiones, salas activas, respuestas de APIs).
- Cliente: app de escritorio (no web) en `desktop/`, Electron + React + TypeScript con electron-vite (D-02, D-13). Diseño "Club" (D-24): usar los tokens de `styles/tokens.css` (lima como único color de marca) y los resortes de `lib/motion.ts`; nada de vidrio, desenfoques, degradés de colores ni chispitas. La ventana nunca ve tokens. Ya no se usa Angular.
- Tests: JUnit + Testcontainers. CI con GitHub Actions.
- Deploy: VPS de Hetzner (D-31, `docs/vps.md`) con servicios de usuario de systemd, Postgres y Redis en Docker, abierto con Tailscale Funnel. Misma URL que cuando corría en la PC. Cada push a `main` que toque `backend/` se despliega solo cuando CI pasa (D-33).

## Arquitectura

- Módulos: identidad (usuarios, Steam), catálogo (juegos, etiquetas, gratis), grupos (salas, invitaciones), recomendación.
- Regla de oro: el recomendador NUNCA llama a APIs externas en vivo. Un worker (Spring Scheduler) sincroniza en segundo plano y guarda todo en Postgres.
- Cada API externa va detrás de una interfaz propia, para poder cambiar de proveedor sin romper nada.

## Fuentes de datos

- Steam Web API: biblioteca y horas jugadas. Solo funciona con perfiles públicos (si es privado, vuelve vacío).
- Login con Steam vía OpenID para obtener el Steam ID.
- IGDB (Twitch): catálogo, géneros, modos multijugador. Límite de 4 pedidos por segundo. Revisar los términos de uso comercial antes de cobrar.
- GamerPower API: regalos de juegos activos (sin key, citar la fuente).
- FreeToGame API: juegos free-to-play.

## Motor de recomendación

1. Nivel 1 (MVP): filtros (multijugador, hardware, presupuesto) + puntaje por perfil pesado por horas jugadas. Combinar el grupo penalizando al que menos disfrutaría. 3 opciones de géneros distintos.
2. Nivel 2 (meses 3 y 4): embeddings con un modelo local (hecho, D-29) + explicaciones generadas con IA.
3. Nivel 3 (meses 5 y 6): ajustar los pesos con el feedback ("¿les gustó?") y filtrado colaborativo.

Métrica principal: de las recomendaciones aceptadas, cuántas terminan con más de 2 horas jugadas.

## Comandos

```
docker compose up -d                                   # Postgres (5434) y Redis (6380)
cd backend && ./mvnw clean verify                      # build + tests (necesita Docker)
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=web      # API
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=worker   # sincronización en segundo plano
cd desktop && npm install && npm run dev                # app de escritorio (QJ_API_URL, por defecto localhost:8080)
cd desktop && npm test && npm run typecheck && npm run e2e   # tests de la app
cd desktop && MAIN_VITE_API_URL=<url> npm run dist:linux     # AppImage (Windows: GitHub Actions)
./scripts/desplegar.sh                                  # a mano (el CD lo hace solo): sube el backend al VPS, vuelve atrás si no arranca
./scripts/servidor.sh estado|logs|apagar|prender|ssh   # el backend público en el VPS (puerto 8085, Funnel 10000)
./scripts/publicar-version.sh X.Y.Z "notas"             # publica la app; las instaladas se actualizan solas
```

Las variables van en `.env` en la raíz (ver `.env.example`); no se commitea. Estado y pendientes: `docs/progress.md`.

## Forma de trabajo

- Proponer un plan (entidades, clases, endpoints, tests) y esperar aprobación antes de escribir código de un módulo.
- Siempre con tests: Testcontainers para base y Redis, WireMock para APIs externas (nunca contra sitios reales).
- Al terminar un hito: tests pasando, `docker compose up` funcionando y una nota en `docs/progress.md`.
- Si algo no se pudo verificar (por ejemplo, contra la API real), decirlo en `docs/progress.md`.

## Reglas de foco

- Un solo proyecto grande hasta junio de 2027. Las ideas nuevas van a "Ideas para después" y no se tocan.
- Algo visible cada semana. Usuarios reales (mi grupo de amigos) desde el mes 2.
- Nada de reescribir desde cero: refactorizar de a partes.
- Preferir siempre la solución más simple que cumpla la meta del mes.

## Ideas para después (no tocar todavía)

- Música para jugar: conectar Spotify y recomendar temas según el tipo de juego. Ojo: Spotify cerró los endpoints de recomendaciones y de características de audio para las apps nuevas (nov 2024), así que el análisis musical habría que hacerlo con un modelo propio.
