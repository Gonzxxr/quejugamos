# Registro de decisiones

Cada decisión lleva su contexto y su motivo. Si una cambia, no se borra: se marca como reemplazada y se agrega la nueva.

## D-01: Monolito modular con dos procesos (web y worker)
- **Fecha:** 13 dic 2026 · **Estado:** vigente
- **Decisión:** un solo código base, que corre como `web` (API) o como `worker` (sincronización y cálculos) según el perfil de Spring.
- **Motivo:** el trabajo pesado es la ingesta, no servir lecturas. Separar los procesos permite escalarlos y reiniciarlos por separado. Los microservicios serían sobreingeniería para un equipo de una persona.
- **Revisar cuando:** un módulo necesite escalar muy distinto del resto.

## D-02: Cliente de escritorio con Electron
- **Fecha:** 13 dic 2026 · **Estado:** vigente
- **Decisión:** la app es de escritorio (no una web). Se empaqueta con **Electron**. El backend sigue en **Java + Spring Boot**.
- **Qué es Electron:** un "navegador Chromium + Node.js" metido dentro de un instalador. La interfaz se escribe con tecnologías web (HTML, CSS, TypeScript) y corre como una ventana de escritorio, con acceso al sistema (hardware, archivos, deep links). Lo usan VS Code, Discord y Slack.
- **Qué es Tauri:** lo mismo en concepto, pero usa el navegador del sistema en lugar de traer uno propio, y la parte nativa se escribe en Rust. Instaladores de ~10 MB contra ~100 MB, pero hay que aprender Rust y el navegador cambia según el sistema operativo (más pruebas).
- **Motivo de elegir Electron:** todo el código queda en TypeScript, no se suma un lenguaje nuevo en medio del proyecto, hay mucha documentación y el comportamiento es idéntico en todos los sistemas. El tamaño del instalador no importa para una app de juegos.
- **Una app de escritorio permite:** detectar el hardware real y, a futuro, los juegos instalados, que alimenta el filtro de hardware.
- **Framework de UI: React** (con TypeScript y Vite). Reemplaza a Angular, que figuraba en el plan original. Motivo: es lo más usado y más buscado en el mercado, tiene más ecosistema y más plantillas listas para Electron. Para esta app no hay diferencia de rendimiento relevante entre frameworks, así que pesó el aprendizaje y la empleabilidad.
- **Impacto en el plan:** donde el `CLAUDE.md` original decía Angular, ahora es React. Los gráficos y componentes de UI se eligen después, al llegar a la primera pantalla.

## D-03: Solo Steam al principio, modelo abierto a otras plataformas
- **Fecha:** 13 dic 2026 · **Estado:** vigente
- **Decisión:** se implementa solo Steam, pero la identidad usa `linked_account(provider, external_id)` y los juegos `game_external_id`, y cada fuente va detrás de una interfaz propia.
- **Motivo:** Epic, PSN y Xbox no tienen APIs abiertas equivalentes. Modelar el soporte multiplataforma es barato; implementarlo no.

## D-04: Una sola región (Argentina); precio en USD y precio final en ARS con impuestos
- **Fecha:** 13 dic 2026 · **Estado:** vigente
- **Decisión:** una región al principio. Se guarda el **precio base en USD** que informa Steam y se muestra además el **precio final estimado en ARS con impuestos**, calculado por nosotros. `region` es una columna en las tablas de precios para poder expandir sin migrar.
- **Cómo se calcula el ARS:** `precio USD × cotización del dólar × (1 + suma de impuestos vigentes)`. La cotización viene de una fuente configurable (a verificar cuál; el dólar tarjeta/solidario es el que aplica a compras en Steam) y los impuestos están en una tabla `tax_rule` con fecha de inicio y de fin.
- **Por qué no se leen Steamcito ni Impuestito:** son extensiones de navegador, no APIs. Scrapearlas sería frágil y puede violar sus términos. Se usan solo para **verificar** que nuestro cálculo coincide.
- **Por qué los impuestos son datos y no código:** cambiaron varias veces (hubo recargos del 75% y después bajas) y las fuentes no coinciden en el valor vigente. Cuando cambien, se agrega una fila a `tax_rule` sin tocar código ni recalcular el historial.
- **El precio ARS es una estimación.** La interfaz lo dice así. Para que sea confiable, cada precio mostrado guarda con qué cotización y qué reglas se calculó.
- **Confirmado por Gonza (13 dic 2026):** Steam ya maneja todo en USD en Argentina, no hay precio en ARS. El dato crudo siempre es USD.
- **Impuestos encontrados por Gonza (13 dic 2026):** IVA 21% más la percepción de Ingresos Brutos (IIBB) de la provincia. En Buenos Aires es 2%, así que el recargo ronda el **23%**. Es el punto de partida para cargar `tax_rule`.
- **Decisión de Gonza (13 dic 2026):** se usa **directamente el IIBB de Buenos Aires (2%)**, sin selector de provincia. La columna `jurisdiction` de `tax_rule` queda para poder sumar provincias más adelante (`AR` para IVA, `AR-B` para Buenos Aires).
- **Cotización:** se usa el **dólar tarjeta**.
- **Pendiente de verificar antes de mostrar el ARS:** si hay otra percepción además de IVA e IIBB (por ejemplo de Ganancias) vigente hoy. Se comprueba comparando con el precio final real de un juego en Steamcito o en el resumen de la tarjeta.

## D-05: Cola de trabajos en Postgres y patrón outbox; sin Kafka por ahora
- **Fecha:** 13 dic 2026 · **Estado:** vigente
- **Decisión:** la cola es una tabla `sync_job` consumida con `FOR UPDATE SKIP LOCKED`. Los eventos de dominio se escriben en `outbox_event` dentro de la misma transacción que el cambio.
- **Motivo:** el volumen esperado son miles de eventos por hora, no por segundo. Postgres alcanza y es una pieza menos para operar. El outbox hace que pasar a Kafka después sea cambiar quién publica, sin tocar la lógica.
- **Se pasa a Kafka cuando:** haya varios consumidores independientes de los mismos eventos, haga falta reprocesar historial de eventos, o la cola en Postgres se vuelva un cuello de botella medido.

## D-06: La recomendación nunca llama a APIs externas en vivo
- **Fecha:** 13 dic 2026 · **Estado:** vigente (viene del CLAUDE.md)
- **Decisión:** `web` y el recomendador leen solo de Postgres/Redis. El `worker` es el único que habla con terceros.
- **Motivo:** los terceros tienen límites duros y caen. La latencia y la disponibilidad de la app no pueden depender de ellos.

## D-07: "Con quién lo jugó" se infiere de bibliotecas y horas
- **Fecha:** 13 dic 2026 · **Estado:** vigente
- **Decisión:** se calcula la afinidad entre amigos por juego (quién lo tiene, cuántas horas, qué tan reciente) a partir de bibliotecas y lista de amigos públicas, más el cambio entre snapshots de horas.
- **Motivo:** Steam no expone partidas compartidas. La interfaz debe presentarlo como señal ("3 amigos le dedicaron más de 40 h"), no como hecho de que jugaron juntos.

## D-08: Spotify queda para después y sin depender de recomendaciones de Spotify
- **Fecha:** 13 dic 2026 · **Estado:** vigente, fuera del alcance de los 6 meses
- **Decisión:** se conectaría con `linked_account(provider = SPOTIFY)`. Las recomendaciones musicales se resolverían con un modelo propio.
- **Motivo:** Spotify cerró sus endpoints de recomendaciones y de características de audio para apps nuevas (nov 2024).

## D-09: Catálogo desde la tienda de Steam, en inglés y con descripciones en texto plano
- **Fecha:** 13 dic 2026 · **Estado:** vigente
- **Decisión:** las fichas de los juegos se traen de `store.steampowered.com/api/appdetails` (sin key), en **inglés**, y las descripciones se guardan **como texto plano**, sin HTML. IGDB queda como segunda fuente solo si Steam resulta insuficiente.
- **Motivo:** Steam usa los mismos ids que ya tenemos, así que no hay que emparejar por nombre, que es frágil. Los textos en un solo idioma son homogéneos para el análisis y los embeddings futuros; la interfaz se traduce aparte. El HTML con imágenes y estilos solo mete ruido.
- **Límites:** el rate limit de la tienda no está documentado (se habla de ~200 pedidos cada 5 minutos). Se configuró uno propio y más conservador (30 por minuto). Una biblioteca grande se completa en segundo plano, con prioridad más baja que sincronizar bibliotecas.
- **Normalizaciones:** "Free To Play" no es un género (ya está en `is_free`) y "Early Access" es un estado, no un género (columna `early_access`). Las fechas imprecisas ("2027", "Sep 2026") quedan nulas en vez de inventar un día.
- **Refresco:** una ficha se vuelve a pedir a los 30 días; un juego que Steam no tenía, a los 7 días.
- **Tags de la comunidad (por ejemplo "Roguelike") no vienen en esta API.** Hasta tener otra fuente, el recomendador se apoya en géneros, modos y descripción.

## D-10: Recomendador nivel 1: puntaje, grupo y diversidad
- **Fecha:** 14 dic 2026 · **Estado:** vigente
- **Gusto por jugador:** cada juego aporta `log(1 + horas)` a sus géneros (×1,5 si se jugó en las últimas 2 semanas), normalizado a 0–1. El logaritmo evita que un juego con cientos de horas aplaste al resto. El software de la biblioteca (Wallpaper Engine) no cuenta para el gusto.
- **Puntaje de un juego para un jugador:** 60% afinidad de géneros + 40% historial (`log(1 + horas) / log(101)`, tope 1) + 0,1 si lo jugó hace poco.
- **Grupo:** `0,5 × promedio + 0,5 × mínimo`, para que no gane un juego que a uno no le gusta nada.
- **Diversidad:** selección voraz que resta 0,6 × la superposición de géneros (Jaccard) con lo ya elegido. Con 0,35 un test mostró que salían tres shooters seguidos; con 0,6 entra la alternativa si existe. Steam no indica el género principal, así que "géneros distintos" se aproxima en vez de exigirse.
- **Candidatos:** juegos que tienen todos + los 300 gratis más populares (de `game_popularity`). Sin precios todavía, el presupuesto se reduce a "solo gratis".
- **Exclusiones:** sin ficha, `kind` distinto de GAME, sin géneros, géneros de software, y nombres con "Playtest". Para un grupo: multijugador y no solo local.
- **Razones** con reglas, no con un LLM.
- **Revisar cuando:** haya feedback real (nivel 3) para ajustar los pesos en vez de elegirlos a mano.

## D-11: El modo grupo funciona con salas y código, no con ids de usuario
- **Fecha:** 14 dic 2026 · **Estado:** vigente
- **Decisión:** para recomendar en grupo hay que estar en una sala; se entra con un código de 6 caracteres que vence a las 24 h. Entrar es aceptar que el grupo vea las horas de cada uno en las razones.
- **Motivo:** permitir recomendar con ids de cualquier usuario expondría bibliotecas ajenas sin consentimiento. Para quien no es integrante, la sala no existe (404). Los códigos incorrectos se limitan a 10 cada 10 minutos por usuario.

## D-12 (pendiente de decidir): Qué es "recomendar" en modo solo
- **Fecha:** 14 dic 2026 · **Estado:** abierta
- **Lo que pasa hoy:** con los datos reales de Gonza, el top 3 solo son sus tres juegos más jugados (CS2, ROB RUN, FC 27). Las razones son correctas, pero no descubre nada.
- **Por qué:** (1) el catálogo solo tiene juegos de bibliotecas cargadas, así que no hay nada nuevo que proponer; (2) el 40% de historial premia lo que ya juega mucho, que para "qué jugamos esta noche" en grupo está bien, pero para descubrir solo no.
- **Opciones:** cargar al catálogo los juegos más populares de Steam (para tener qué descubrir); y que el modo solo tenga dos variantes: "lo de siempre" y "algo nuevo" (sin peso de historial, priorizando lo que no tiene o tiene sin jugar).
