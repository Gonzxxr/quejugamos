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
- **Cotización:** se usa el **dólar oficial** (venta, de dolarapi.com). Los recargos van todos en `tax_rule`, sobre la misma base, sin componerse.
- **Verificado por Gonza (14 dic 2026), reemplaza lo anterior:** US$ 10 en Steam se pagan **$ 20.026 con cualquier tarjeta**, con el oficial a 1.655. `10 × 1.655 × 1,21 = 20.025,5`: hoy **solo se cobra el IVA del 21%**. Ni la percepción de Ganancias (30%) ni la de IIBB Buenos Aires (2%) están en ese precio. La migración V5 las había cargado (el "dólar tarjeta" como oficial + 30%) y V6 las borra: fueron una carga equivocada, no impuestos que vencieron. Si vuelve alguno, se agrega una fila nueva con su `applies_from`. Un test fija este caso real (US$ 10 → $ 20.026).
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

## D-12: El modo solo propone juegos nuevos, no los que ya jugás
- **Fecha:** 14 dic 2026 · **Estado:** vigente (commit 7441ce4)
- **Problema:** con el nivel 1 original, el top 3 de Gonza eran sus tres juegos más jugados (CS2, ROB RUN, FC 27). Las razones eran correctas, pero no descubría nada.
- **Lo implementado:** (1) el catálogo se amplía con los juegos más populares de Steam (SteamSpy, no oficial) y sus tags de la comunidad con votos; (2) solo entran juegos **nuevos** para todos (nadie le dedicó más de 2 horas, el mismo umbral que la métrica principal); (3) el puntaje es afinidad por tags (70%) y géneros (30%) contra el perfil de lo que juega, más calidad (Wilson sobre reseñas); un juego que nadie tiene necesita 500 reseñas y 65% de calidad; (4) filtros de presupuesto en pesos, solo gratis y modo (coop o PvP).
- **Ajuste del 14 dic 2026:** un juego sin tags (todavía sin cargar) se medía solo por géneros y sacaba afinidad 1 con un género amplio como "Action", ganándole a juegos que sí se parecían. Ahora, si el perfil tiene tags, la parte de tags de ese juego cuenta como 0: todos los juegos de una persona se miden en la misma escala.
- **Decisión de Gonza (14 dic 2026):** no hace falta una variante "lo de siempre": lo que ya juega lo sabe; la app es para descubrir.

## D-13: Cliente de escritorio: la ventana no ve tokens, login por loopback y estética Apple
- **Fecha:** 14 dic 2026 · **Estado:** vigente
- **Estructura:** `desktop/` con **electron-vite**, React 19 y TypeScript. Sin librería de componentes: CSS propio con tokens.
- **La ventana no ve tokens ni hace pedidos de red.** Todo lo que toca la sesión corre en el proceso principal; la ventana solo tiene `window.api` con 8 funciones puntuales (nada genérico como "pedí esta URL"). Si la interfaz tuviera un XSS (por ejemplo, un nombre de juego malicioso), no podría robar la sesión ni hablar con el backend por su cuenta. De yapa, el backend no necesita CORS.
- **Ventana bloqueada:** `contextIsolation`, `sandbox`, sin `nodeIntegration`, CSP (`script-src 'self'`, imágenes solo de `*.steamstatic.com`, `connect-src 'none'`), sin navegar a otro sitio, sin abrir ventanas y sin permisos. Hay una prueba de punta a punta que lo verifica.
- **Login por loopback** en `127.0.0.1` con puerto al azar (lo que recomienda el RFC 8252 para apps nativas). Se eligió antes que el deep link `quejugamos://` porque no depende de registrar el protocolo en cada sistema operativo y funciona igual en desarrollo.
- **Token de refresco cifrado con `safeStorage`.** En Linux, Chromium cae a `basic_text` (no es cifrado real) en escritorios que no reconoce, como Hyprland: por eso se pide `gnome-libsecret` explícitamente, y si igual queda en `basic_text` no se guarda nada.
- **Renovación única:** el backend rota el token de refresco y, si alguien presenta uno ya usado, revoca todas las sesiones (ver el hito de login en `progress.md`). Si dos pedidos renovaran a la vez, el segundo dispararía esa revocación. Hay un test que lo reproduce rompiendo la renovación única.
- **Estética (pedido de Gonza):** "fluida, estilo Apple, que se sienta de alta calidad". Colores de sistema de Apple en modo oscuro, materiales translúcidos (`backdrop-filter`), Inter Variable incluida en la app (lo más parecido a San Francisco que se puede distribuir), resortes físicos con `motion` (una sola fuente en `lib/motion.ts`), transición compartida al abrir una tarjeta y fondo ambiental con la portada desenfocada. Respeta "reducir movimiento" del sistema.
- **Nombre y avatar de Steam:** `GetPlayerSummaries` en cada sync. Es un extra: si falla o no hay cupo del rate limiter, la biblioteca igual se sincroniza.

## D-14: Qué tags cuentan como gusto, peso por rareza y juegos solo VR afuera
- **Fecha:** 14 dic 2026 · **Estado:** vigente
- **Problema (visto con las 48 recomendaciones reales de Gonza):** casi todas decían "Tiene lo que más jugás: Multiplayer, Shooter, Action". En el catálogo, "Singleplayer" está en el 79% de los juegos, "Action" en el 51% y "Multiplayer" en el 37%: no distinguen nada. Además apareció Propagation VR en "solo gratis", un juego que solo se juega con visor.
- **Tags que no son gusto (`TagVector.NOT_TASTE`):** los que dicen cómo se juega o cómo se vende (Singleplayer, Multiplayer, Co-op, PvP, Free to Play, Early Access, VR...) se descartan. El modo ya lo cubren los filtros y su propio motivo. Se traen 20 tags por juego para que queden hasta 15.
- **Peso por rareza (`TagRarity`, la idea de TF-IDF):** cada tag pesa `ln(juegos con tags / juegos con ese tag)`, con un piso de 0,1. Se calcula en cada pedido (son unos cientos de filas). Con menos de 200 juegos con tags, la frecuencia no dice nada y todos pesan 1.
- **Resultado con los datos reales:** los motivos pasaron a ser "FPS, Competitive, e-sports", "Extraction Shooter" o "Action Roguelike, Looter Shooter", y entraron juegos más parecidos (Hunt: Showdown, PAYDAY, Titanfall 2, Rainbow Six Siege).
- **Efecto secundario conocido:** un tag raro pero anecdótico pesa de más. Vampire: The Masquerade – Bloodlines sube porque comparte "Vampires" con Vampire Survivors. Se resuelve mejor con embeddings (nivel 2), que comparan el juego entero. **Resuelto en el ranking por D-29 y en los motivos por D-41.**
- **Solo VR:** la señal confiable es la categoría oficial "VR Only" de la tienda (el tag "VR" de la comunidad también lo tienen juegos que solo admiten VR, como Subnautica). Se guarda en `game_mode.vr_only` (V8) y esos juegos no son candidatos. V8 manda a releer la ficha de los juegos con tag VR; hasta que se relee, no se recomiendan.

## D-15: Modo grupo en la app: sondeo cada 3 s, resultado compartido y "¡Jugamos este!"
- **Fecha:** 14 dic 2026 · **Estado:** vigente
- **Tiempo real con sondeo, no SSE:** la app consulta la sala cada 3 s mientras está a la vista (frena si la ventana está oculta y no superpone consultas). La vista de la sala es liviana: integrantes, y de la última recomendación solo el id, quién la pidió y qué eligieron. Para salas de hasta 8 personas es lo más simple que cumple. SSE (previsto en la arquitectura) queda para cuando haga falta algo bidireccional, como votar en vivo.
- **Resultado compartido:** cada recomendación de una sala se guarda completa (`recommendation.result`, V9). Cuando la sala informa una última recomendación nueva, el resto la pide (`GET /rooms/{id}/recommendations/latest`) y ve exactamente lo mismo que vio quien la pidió: mismos juegos, precios y motivos, sin recalcular. "Ver más" en una sala es una recomendación nueva con más juegos.
- **"¡Jugamos este!":** `POST /rooms/{id}/recommendations/{rec}/accept`. Hay un elegido por recomendación (elegir otro lo reemplaza) y se guarda quién lo eligió (`accepted_by`). Completa `accepted_at`, que alimenta la métrica principal. Una recomendación nueva empieza sin elegido.
- **Volver a la sala:** `GET /me/rooms` devuelve las salas abiertas del usuario; al abrir "Grupo", la app entra directo a la más nueva.
- **Textos "para ustedes" (pedido de Gonza):** en una sala, el resultado se titula "Para ustedes", la lista "Más para ustedes" y el detalle "Por qué se lo recomendamos". Cada juego muestra, para cada integrante, un anillo (en la tarjeta) y una barra (en el detalle) con cuánto encaja con lo que juega: el puntaje por jugador que el backend ya calculaba.
- **Seguridad:** el código de sala se valida en el proceso principal con el mismo alfabeto que el backend; los ids tienen que ser enteros positivos (la ventana no arma rutas). Copiar el código lo hace el proceso principal y solo acepta algo con forma de código.

## D-16: Probar con amigos: Tailscale Funnel e instaladores sin firma
- **Fecha:** 14 dic 2026 · **Estado:** vigente (hasta tener un servidor propio)
- **Decisión de Gonza:** (reemplazado en parte por D-25: ahora el backend queda prendido) el backend se abre a internet con **Tailscale Funnel**, desde su PC, solo mientras prueban (`scripts/probar-con-amigos.sh` lo abre y lo cierra con Ctrl+C). Gratis y sin servidor; la contra es que la PC tiene que estar prendida.
- **Puerto 10000 de Funnel:** el 8443 ya lo usa el webhook de WhatsApp del agente del taller, que también apunta a `127.0.0.1:8080`. Los dos proyectos no pueden correr a la vez en ese puerto; el script lo verifica antes de arrancar.
- **`PUBLIC_BASE_URL` = la URL de Funnel, solo mientras corre el script:** el login de Steam (OpenID) vuelve a esa dirección, que tiene que ser alcanzable desde la máquina del amigo. El script la calcula desde Tailscale y la exporta; el `.env` queda con `localhost` para desarrollar solo (si no, el login no vuelve cuando Funnel está cerrado).
- **Superficie pública:** solo `/api/v1/auth/**` y `/actuator/health` responden sin token; el resto da 401. Verificado por el camino público real (DNS externo → relay de Funnel).
- **Instaladores:** electron-builder; Windows (NSIS) se arma en GitHub Actions con una máquina Windows (no hay Wine local) y Linux (AppImage) en Actions o local. La URL del backend queda fija al compilar (`MAIN_VITE_API_URL`, variable del repo `QJ_API_URL`). Sin firma: Windows muestra un aviso la primera vez ("Más información → Ejecutar de todas formas").

## D-17: Filtro de hardware: tabla curada propia, se muestra con aviso y solo con permiso
- **Fecha:** 14 dic 2026 · **Estado:** vigente
- **Decisiones de Gonza:** tabla curada propia (verificada con Blender Open Data); lo que no corre **se muestra con aviso**, no se esconde; la PC se usa **solo con permiso explícito**.
- **Por qué una tabla propia:** no hay datos de rendimiento en juegos con una licencia que permita usarlos (GamersNexus, Tom's Hardware, PassMark). Blender Open Data es CC0 pero mide render y no incluye las placas viejas que aparecen en los requisitos (8800 GT, HD 4000, GT 710).
- **Escala de 12 niveles** (8 = GTX 1060 6 GB) en `backend/src/main/resources/hardware/gpus.csv`: 69 grupos de placas con las formas en que aparecen escritas. Las "Laptop GPU" modernas cuentan un nivel menos. Los procesadores van por reglas (generación + gama de Intel Core/Ultra y Ryzen, FX, Core 2...), porque los requisitos los nombran de mil formas.
- **Requisitos sin modelo** ("2 GB VRAM", "DirectX 11") se estiman por memoria de video o versión de DirectX/OpenGL y quedan marcados como aproximados: con esos, el veredicto como mucho es "puede andar justo".
- **Verificación:** sobre 300 requisitos reales, se reconoce la GPU del 92% y la CPU del 96%; sobre el catálogo completo (2.808 juegos), la GPU del 90% de los que la mencionan. Contra Blender Open Data, el orden de la tabla tiene una correlación de Spearman de 0,84 (NVIDIA, CUDA) y 0,96 (AMD, HIP); las inversiones que quedan son render contra juegos (las notebooks nuevas renderizan rápido pero juegan más lento). Se repite con `tools/hardware/check_against_blender.sh`.
- **Veredicto (`HardwareFit`):** placa al nivel o arriba, corre; un nivel abajo, justo; dos o más, no llega. El procesador tolera más (escala más gruesa) y la RAM también (hasta un 25% menos, justo). Manda la peor de las tres. Sin PC o sin requisitos: no se dice nada.
- **Niveles de cada juego guardados** con la versión de la tabla y de las reglas (V10); si cambian, el mantenimiento los recalcula. El de la PC del usuario se calcula al leer, así nunca queda viejo.
- **Detección en la app:** la placa por WebGL (Electron en Linux solo da identificadores PCI), procesador y RAM desde el proceso principal. La RAM se redondea hacia arriba al GB instalado: el sistema informa menos (15,5 de 16) y si no, un juego que pide 16 GB daría "justo". Si el sistema ve otra placa que la activa (notebook con dos placas), se avisa para elegirla a mano. La hoja de permiso muestra exactamente lo que se manda; "Mi PC" deja corregir la placa a mano o borrar todo.

## D-18: Autoactualización desde un repo público solo de instaladores
- **Fecha:** 14 dic 2026 · **Estado:** vigente
- **Decisión de Gonza:** las versiones se publican en **`Gonzxxr/quejugamos-releases`**, un repo **público** que solo tiene los instaladores; el código sigue privado. Una app instalada no puede bajar de un repo privado sin una clave, y una clave no se puede meter en el instalador.
- **Cómo funciona:** `electron-updater` busca una versión nueva al abrir y cada 4 horas, la baja en segundo plano y avisa ("Hay una versión nueva · Reiniciar"). Si no se reinicia, se instala al cerrar la app. Verifica el sha512 publicado en `latest.yml` / `latest-linux.yml`. Solo en la app instalada: en desarrollo y en las pruebas está apagado (`QJ_DISABLE_UPDATES=1` también lo apaga).
- **Publicar:** `./scripts/publicar-version.sh X.Y.Z "notas"`: sube la versión, hace el tag `desktop-vX.Y.Z`, espera que GitHub Actions arme y pruebe los instaladores, y los publica con la sesión de `gh` de Gonza. No hay tokens guardados en GitHub.
- **Avisos del proceso principal a la ventana:** canal de eventos aparte (`onUpdateStatus`); la ventana recibe solo el estado, nunca el evento de IPC.
- **Sin firma de código:** Windows muestra un aviso al instalar la primera vez. La integridad de las actualizaciones la da el sha512 de GitHub, no una firma; firmar cuesta plata y queda para cuando haya más usuarios.
- **Verificado de punta a punta (14 dic 2026):** una 0.1.0 empaquetada vio la 0.1.1 publicada, la bajó, mostró el aviso y al reiniciar quedó instalada (mismo sha512 que el publicado) y se volvió a abrir sola.
- **AppImage y FUSE:** los AppImage necesitan FUSE 2. La PC de Gonza (CachyOS) no lo tiene; la guía para amigos explica cómo instalarlo según la distro.

## D-19: La métrica principal: abrir en Steam cuenta como elegido, por persona, 14 días, más de 2 horas
- **Fecha:** 14 dic 2026 · **Estado:** vigente
- **Decisiones de Gonza:** ventana de **14 días**; la métrica principal es **por persona**; en vez de marcar una casilla, un botón **"Ver en Steam"** que lleva al juego y cuenta como elegido; si abren varios, **se miden todos**.
- **Qué cuenta como elegido:** "Ver en Steam" (`OPENED`, para quien lo tocó) y "¡Jugamos este!" en una sala (`CHOSEN`, para cada integrante, y además abre Steam a quien lo eligió). Tabla `game_acceptance` (V11). En una sala, elegir otro juego ya no borra el anterior: la sala muestra el último y se miden todos.
- **Caso:** una persona y un juego, desde la primera vez que lo abrió o eligió (aunque aparezca en varias recomendaciones). **Llegó** si el historial diario de horas muestra más de 2 horas dentro de los 14 días siguientes; **no llegó** si pasaron los 14 días (también si nunca lo compró); si no, **pendiente**.
- **El porcentaje sale solo de los casos cerrados** (llegó + no llegó); los pendientes se muestran aparte, para que al principio no parezca un fracaso. Se separan "abiertos en Steam" de "elegidos en grupo" (abrir es una señal más débil: alguien puede abrir tres para curiosear). De apoyo: grupos donde llegó al menos la mitad, y casos cerrados por semana.
- **Seguimiento diario:** el worker sincroniza cada 6 horas a quien tenga casos abiertos y no se haya sincronizado en 20 horas. Sin esto, saber si jugó dependería de que toque "Sincronizar".
- **Solo administradores:** `GET /api/v1/admin/metrics` y la pantalla "Métricas" para los Steam IDs de `ADMIN_STEAM_IDS`; para el resto el endpoint no existe (404). `/me` dice si el usuario es administrador.
- **Seguridad de "Ver en Steam":** el proceso principal solo abre `steam://store/<número>` (o la tienda web si no hay cliente de Steam), con el número validado; la ventana no puede pedir que abra otra cosa. Primero abre el juego y después lo anota: si no hay conexión, el juego igual se abre.
- **Gráfico:** colores validados con el validador de la guía de visualización (modo oscuro, contra la superficie). Desde D-21: dorado `#c98500` "llegaron", azul `#3987e5` "no llegaron" (validados contra `#1d1915`). Leyenda, tooltip por columna y la misma información como tabla.

## D-20: Empuje colaborativo: lo que les encantó a jugadores con gustos parecidos sube un poco
- **Fecha:** 14 dic 2026 · **Estado:** vigente (adelanto del nivel 3 del plan)
- **Idea de Gonza:** si muchas personas con ciertos gustos eligieron un juego y lo jugaron más de 2 horas, recomendárselo con más prioridad a gente con gustos parecidos, para que se potencien entre sí.
- **Señal:** solo **éxitos reales** de la métrica (D-19): lo abrieron o eligieron desde la app y pasaron las 2 horas en 14 días. Abrir sin jugar no cuenta.
- **Gustos parecidos:** similitud de coseno entre perfiles de gusto (tags pesados por horas, o géneros si alguno no tiene tags), desde **0,5**.
- **Mínimo de evidencia: 3 personas distintas** parecidas (decisión de Gonza para empezar; "después lo ajustamos"). Con menos, el gusto de una o dos personas contaminaría las recomendaciones de todos. Los propios integrantes del grupo no son evidencia de sí mismos.
- **Empuje acotado:** suma como mucho **0,1** (sobre un puntaje de 0 a 1) y nunca más que la mitad de la afinidad propia, multiplicado por qué tan parecidos son. Así un juego que no tiene nada que ver con vos no salta arriba por ser popular, y se limita el efecto "lo que ya se recomienda gana más". En grupo, se promedia por integrante.
- **Motivo sin nombres:** "A 4 jugadores con gustos parecidos a los tuyos les encantó" (en grupo, "a los de ustedes").
- **Parámetros en `application.yml`** (`quejugamos.recommendation.social-proof`): `min-people`, `min-similarity`, `max-boost` y `max-successes` (cuántos éxitos recientes se miran por pedido). Se ajustan sin tocar código.
- **Hoy no hace nada** porque todavía no hay éxitos; se va encendiendo solo cuando la usan los amigos. Si crece mucho, conviene precalcular la evidencia una vez por día en vez de en cada pedido.


## D-21: Diseño "Cartelera": que se vea hecho por una persona, no generado
- **Fecha:** 14 dic 2026 · **Estado:** reemplazada por D-24 (se usó un día, v0.3.0; Gonza pasó a la dirección B). Lo que sigue valiendo de acá: nada de vidrio, desenfoques ni degradés de colores, y los resortes de `lib/motion.ts`.
- **Problema (Gonza):** las animaciones y la fluidez le gustaban, pero la app "se veía muy IA": vidrio esmerilado, manchas de color desenfocadas, degradés azul-violeta, chispitas, todo centrado en tarjetas iguales.
- **Se compararon tres direcciones** con datos reales (`docs/diseno/a-cartelera`, `b-club`, `c-sobrio`). Gonza eligió **A, Cartelera**: la cartelera de un cine o una revista, "lo que te recomendamos para esta noche".
- **Color:** negro cálido `#14110e` con textura de papel muy sutil, tinta crema `#f2e9d8`, un solo acento **tomate** `#ff5b36` (acción principal, volantas, el punto de la navegación) y **dorado** `#f7c873` para las itálicas y los precios. Contraste de texto verificado (tinta 15,6:1, secundaria 7,9:1, tomate 6,1:1); el gris más tenue es solo decorativo.
- **Tipografía:** Fraunces (serif con carácter, en títulos, números y el logotipo) e Instrument Sans (lectura). Las dos con licencia OFL y **empaquetadas en la app** (`@fontsource-variable`), sin pedir nada a internet, por la CSP. Sale Inter.
- **Composición:** títulos de dos líneas con la segunda en itálica dorada ("Para esta noche, / tres que van con vos."), volanta con la fecha, una recomendación **destacada** y dos chicas, números calados 01/02/03, el precio como **entrada troquelada** (pesos y dólares), los motivos como **prosa** en vez de viñetas, separadores de línea fina en vez de tarjetas flotantes. Sin vidrio, sin desenfoques, sin la portada gigante de fondo.
- **Voz:** la navegación es texto sin íconos: "Para esta noche · Con amigos · Tu biblioteca · Tu PC". Logotipo "qué jugamos?" con el signo en itálica tomate; el ícono de la app es ese signo.
- **Se mantiene:** los resortes de `lib/motion.ts` (aparición escalonada, la ficha que se abre desde la tarjeta, el indicador que se desliza en la navegación).

## D-22: Filtro por estilo (roguelike, granja, terror...)
- **Fecha:** 14 dic 2026 · **Estado:** vigente
- **Pedido de Gonza:** filtrar por más que cooperativo y PvP: roguelike, granja, etc.
- **19 estilos** con nombre en castellano (`Style`), cada uno agrupando las grafías de Steam ("Rogue-like", "Rogue-lite", "Action Roguelike"...). La lista sale del backend (`GET /api/v1/styles`): la app no tiene copia.
- **Cuándo un juego "es" de un estilo:** si ese tag tiene **al menos la mitad de los votos del tag más votado del juego**, mirando los **votos crudos**. Con el peso por rareza que usa el gusto (D-14) un tag raro poco votado pesaba fuerte, y "Granja" traía Crime Scene Cleaner y "Carreras" GTA V. Con votos crudos: Granja = Forager, Stardew; Carreras = Forza Horizon 5.
- **Varios estilos = cualquiera de ellos** (unión). Sirve igual para vos y para la sala. En la app son etiquetas que se prenden y apagan, con "Limpiar".
- **"Estrategia" pide además el género "Strategy" de Steam** (15 dic): la comunidad vota "Strategy" casi parejo con todo, y el tag solo traía JRPGs (Persona 5 Royal, Metaphor), terror (Ultimate Custom Night) o shooters (World of Tanks). El género lo pone el estudio. En el catálogo real saca 50 de 619 juegos, casi todo ruido; se pierden pocos legítimos (Bad North, Mount & Blade: Warband). Arma 2 queda: tiene el género y es táctico. Los demás estilos siguen solo con tags; si otro se ensucia, se le pide un género igual.

## D-23: "Lo tenemos todos" y "Alguno lo tiene": recomendar de las bibliotecas
- **Fecha:** 15 dic 2026 · **Estado:** vigente
- **Pedido de Gonza:** poder ver juegos que ya tienen todos en la biblioteca, y otra opción con los que ya tienen.
- **Tres opciones** (en una sala; solo hay "Nuevos" y "Ya los tengo"):
  - **Nuevos** (por defecto, lo de siempre): nadie le dedicó más de 2 horas.
  - **Lo tenemos todos:** solo juegos que tiene cada integrante, jugados o no. Se puede jugar ya: no se compra nada, así que el presupuesto y "solo gratis" no cuentan.
  - **Alguno lo tiene:** juegos que tiene al menos uno, jugados o no; los demás lo comprarían dentro del presupuesto.
- **Motivos honestos:** "Lo tienen todos y casi no lo jugaron" ya no se dice si lo jugaron mucho; pasa a "Lo tienen todos: se puede jugar ya" (y solo, "Ya lo tenés: le dedicaste 600 horas").
- **Efecto en la métrica (D-19), V12:** al abrir o elegir un juego se guarda cuántos minutos tenía la persona (`baseline_minutes`) y las 2 horas se cuentan **desde ahí**. Sin esto, elegir un juego que alguien ya jugó 600 horas contaría como éxito al instante y falsearía la métrica y el empuje colaborativo (D-20). Lo anotado antes se corrigió con la última foto de horas anterior al día de la elección.

## D-24: Diseño "Club" (dirección B): una app de amigos, no un catálogo
- **Fecha:** 15 dic 2026 · **Estado:** vigente (reemplaza a D-21)
- **Por qué:** Gonza había elegido Cartelera (A), pero los amigos que la probaron dijeron que la B pega más con la app, y Gonza coincidió. Se vuelve a las mocks de `docs/diseno/b-club.*`.
- **Color:** negro azulado `#101114`, superficies `#1a1b20` y riel `#16171b`, tinta `#f4f4f0`, **lima eléctrico** `#d4ff3a` como único color de marca (acción principal, ranking, motivos, "Corre"). Contraste verificado: tinta 17,1:1, secundaria 7,8:1, lima 16,3:1; el gris más tenue es solo decorativo. Estados con su color pero siempre con texto o ícono.
- **Tipografía:** Bricolage Grotesque (títulos, números, precios) y Geist (lectura), las dos con licencia OFL y **empaquetadas** (`@fontsource-variable`), sin pedir nada a internet por la CSP. Salen Fraunces e Instrument Sans.
- **Forma:** esquinas amplias (tarjetas de 20 px), todo en pastillas (filtros, botones, avisos), borde fino de 1,5 px, sin vidrio ni sombras salvo en lo que flota.
- **Marca:** un cuadrado lima torcido con "¿?" (logo de la barra, ícono de la app, login y página de vuelta de Steam). El título lleva la **palabra importante resaltada** en lima y un poco torcida: "¿Qué *jugamos* hoy, Gonza?".
- **Pantalla "Vos":** grilla 1,35 / 1 / 1 (la primera, más grande), el número del ranking en un círculo sobre la portada, motivos con una barra lima a la izquierda, precio en pesos grande con los dólares chicos, "Corre" como pastilla lima, y la lista larga en una tarjeta con filas.
- **Navegación:** riel angosto de 92 px con palabras cortas: Vos · Grupo · Juegos · PC (y Métricas para administradores).
- **Se mantiene:** los resortes (aparición escalonada, el fondo que se desliza en la navegación y en las pastillas), la ficha en CSS (D-23) y los colores del gráfico de métricas (dorado `#c98500` y azul `#3987e5`, validados en D-19; sobre la superficie nueva dan 5,6:1 y 4,7:1).

## D-25: El backend queda prendido como servicio en la PC de Gonza
- **Fecha:** 15 dic 2026 · **Estado:** vigente
- **Pedido de Gonza:** después de la primera prueba con un amigo (salió bien), que la app ande sin tener que correr un script cada vez.
- **Dos servicios de usuario de systemd** (`deploy/quejugamos-web.service` y `quejugamos-worker.service`): arrancan con la PC, aun sin iniciar sesión (`loginctl enable-linger`), y si se caen systemd los relanza a los 5 s. Postgres y Redis ya se reinician solos con Docker. Corren un JAR copiado a `~/.local/share/quejugamos/`: compilar en el repo no toca lo que está andando.
- **Puerto 8085**, no 8080: el 8080 es del webhook de WhatsApp del agente del taller; así los dos pueden correr a la vez. Funnel sigue en el **10000** (ahora apunta al 8085), así que las apps instaladas no cambian.
- **`PUBLIC_BASE_URL`** del servicio sale de `~/.config/quejugamos/servicio.env` (lo escribe `servidor.sh instalar` desde Tailscale). El `.env` sigue con `localhost` para desarrollar con `mvnw` en el 8080 al mismo tiempo (comparten base; dos workers a la vez no se pisan por `SKIP LOCKED`).
- **Desplegar = `./scripts/desplegar.sh`:** compila (sin tests: los corre CI), reemplaza el JAR, reinicia y espera la salud. Si el proceso se cae (lo ve en el contador de reinicios de systemd) o no responde en 2 minutos, vuelve al JAR anterior.
- **`./scripts/servidor.sh apagar`** cierra Funnel y apaga el backend (queda apagado aunque se reinicie la PC) hasta `prender`.
- **Por qué no un VPS todavía:** cuesta plata y para un grupo de amigos alcanza. La contra: con la PC apagada no anda. Pasar a un VPS cuando haya usuarios fuera del grupo o cuando la PC apagada empiece a molestar.
- **Abierto a internet todo el tiempo:** sin token solo responden el login de Steam y `/actuator/health`. Si se abre a más gente, sumar un límite de pedidos por IP.

## D-26: "¿Les gustó?": una pregunta por juego elegido, cuando se cierra su caso
- **Fecha:** 15 dic 2026 · **Estado:** vigente
- **Pedido de Gonza:** saber si les gustó lo que eligieron, que es lo que necesita el nivel 3. Y si no llegaron a jugarlo, por qué, **pero que respondan solo si quieren**.
- **Cuándo se pregunta:** una vez por caso de la métrica (persona y juego, D-19), **cuando se cierra**, con una tarjeta arriba de "Vos". Si pasó las 2 horas: "¿Te gustó?" con **Me encantó · Estuvo bien · No era para mí** (tres, para distinguir "bien" de "encantó"). Si pasaron los 14 días sin llegar: "¿Qué pasó?" con **Todavía no lo compré · Me salió caro · No tenía con quién · No corre en mi PC · Cambié de idea · Otra cosa** y **Prefiero no responder**, que la cierra para siempre y no cuenta como motivo.
- **Sin insistir:** "Ahora no" la esconde 3 días; a la segunda vez no se pregunta más por ese juego. Una tarjeta por vez (la del caso que se cerró último). Los casos cerrados hace más de 30 días no se preguntan. Si no hay conexión, la tarjeta no aparece (nadie la pidió).
- **Tabla `game_feedback` (V13):** una fila por persona y juego, con la respuesta o con cuántas veces se pospuso. Una segunda respuesta reemplaza la primera. El backend rechaza una respuesta que no corresponde a la pregunta del caso (400) y los juegos que la persona no eligió (404).
- **Efecto en las recomendaciones, a propósito mínimo:** el empuje colaborativo (D-20) **no cuenta como éxito lo que la persona marcó "No era para mí"**: lo jugó, pero no le gustó. El resto se junta para el nivel 3; con pocos amigos y pocas respuestas, ajustar pesos sería ruido.
- **Métricas (solo administradores):** cuántos dijeron cada cosa sobre los que respondieron, los motivos de los que no llegaron de más a menos, y cuántos prefirieron no decir. Pocos números: tarjetas y tabla, sin gráfico.
- **La ventana suma tres funciones** (`pendingFeedback`, `answerFeedback`, `snoozeFeedback`): solo ids numéricos y respuestas de una lista cerrada; el proceso principal descarta lo demás sin llamar al backend.
- **Fuera de esta versión:** avisos fuera de la app y una vista de "al grupo le gustó" (las respuestas se guardan por persona).

## D-27: Invitaciones por link, y anotar quién trajo a quién
- **Fecha:** 16 dic 2026 · **Estado:** vigente
- **Pedido de Gonza:** que invitar sea parte de la app y no pasarse un código a mano; si no se puede, un link. Más adelante, algún beneficio según cuánta gente trajo cada uno.
- **El link:** `https://<backend público>/unirme/K7M2QX?de=7`. La página la sirve el backend, sin sesión y **sin consultar la base**: con un código bien formado arma el botón "Abrir en QuéJugamos" (`quejugamos://join/K7M2QX?de=7`) y el link al instalador (`releases/latest` del repo público). Nunca dice si la sala existe (no sirve para averiguar qué salas hay); eso lo valida la app al intentar entrar. En la página solo entra lo que pasó un filtro estricto (seis caracteres del alfabeto de los códigos y un número), más una política que prohíbe scripts.
- **Quien no tiene la app:** instala, inicia sesión y **vuelve a tocar el botón** (o abre la app y escribe el código, que la página le muestra). El link no sobrevive a la instalación: no hay forma confiable de arrastrarlo, y prometerlo sería mentir.
- **La app:** registra `quejugamos://` (Windows al instalar; Linux en el `.desktop`) y toma el link de los argumentos o de `second-instance`. **Nunca entra sola:** muestra una hoja "Te invitaron a una sala" con el aviso de D-11 (el grupo ve tus horas) y "Entrar a la sala" / "Ahora no". Si el link llega antes del login, espera. Si la sala venció o está llena, lo dice y deja cerrar.
- **Seguridad del link entrante:** el proceso principal lo acepta solo si es exactamente `quejugamos://join/<código válido>[?de=<entero>]`; cualquier otra cosa (otro esquema, otra ruta, parámetros extra, números enormes) se descarta. La ventana recibe un código y un número ya revisados. "Copiar link" lo arma el proceso principal con su dirección y mi id.
- **Quién trajo a quién (V14), solo se anota:**
  - `room_member.invited_by`: quién compartió el link con el que entró ese integrante. Solo se toma si esa persona **ya está en la sala** y no es la misma que entra; si no, se ignora sin error.
  - `app_user.referred_by` / `referred_at`: quién trajo a la cuenta. Una sola vez, en la **primera sala a la que entra** una cuenta **de la última semana**, y no cambia después. Una cuenta vieja o que ya usó salas no cuenta como traída.
  - Escribir el código a mano no anota a nadie.
- **Todavía no hay ningún beneficio.** Qué se da y cuándo se cuenta (registrados, o los que siguen usando la app) se decide cuando se defina el beneficio. Ojo al decidirlo: el login es solo con Steam, lo que dificulta inflar el número, pero no lo impide.
- **Invitar dentro de la app (paso 2):**
  - **"Invitar"** en la sala lista a la **gente conocida**: quien compartió una sala o una recomendación de grupo conmigo (la recomendación queda aunque alguien salga de la sala), y mis **amigos de Steam que usan la app**. Primero los que jugaron conmigo. Quien ya está en la sala no aparece.
  - **Amigos de Steam:** el worker los copia junto con la biblioteca (`GetFriendList`, V15 `account_friend`), como extra: si falla o no hay cupo, la biblioteca igual se sincroniza. La amistad es mutua, así que **alcanza con que uno de los dos tenga la lista pública**. Con la lista privada Steam responde 401: se anota (`friends_private`), no se borra lo que había y la app explica cómo hacerla pública.
  - **Solo se puede invitar a gente conocida.** A un desconocido, a uno mismo o a un id que no existe se responde igual (404): no sirve para averiguar quién usa la app. Solo invita quien está en la sala, y la sala tiene que estar vigente.
  - **Sin spam:** una invitación pendiente por persona y sala (invitar dos veces no la duplica), **30 por hora** por persona y, si alguien rechaza, **no se le vuelve a mandar para esa sala** (y a quien invitó no se le dice).
  - **El cartel:** la app consulta cada **10 s** (solo con la ventana a la vista) y muestra "**Juan te invitó a su sala** · Ya son 3", con la misma hoja y el mismo aviso de las horas que el link. "Entrar a la sala" acepta y abre la sala; "Ahora no" la **rechaza**. Si hay un link y una invitación, primero el link. Si varios me invitaron a la misma sala, aceptar resuelve todas.
  - Aceptar usa **las mismas reglas que el link**: sala llena (409), quién invitó en `room_member.invited_by` y, si es una cuenta nueva, `referred_by`.
- **Métricas (paso 3, solo administradores):** sección "Invitaciones" con cuentas nuevas traídas, entradas por invitación (link o app), invitaciones de la app (aceptadas y rechazadas) y quiénes trajeron más gente. Una app nueva contra un backend viejo no muestra la sección (no se rompe la pantalla).
- **Fuera de esta versión:** avisos del sistema operativo cuando la app está minimizada (el cartel aparece al volver), y el beneficio en sí.

## D-28: Página de descarga en GitHub Pages, con clips de la app real
- **Fecha:** 16 dic 2026 · **Estado:** vigente
- **Por qué:** el video de promoción necesita adónde mandar a la gente; la página de releases de GitHub no explica nada y asusta.
- **Dónde:** https://gonzxxr.github.io/quejugamos-releases/, rama `gh-pages` del repo público de instaladores (no toca `main`, de donde la app busca las actualizaciones). Gratis y prendida aunque la PC de Gonza esté apagada. Si se compra un dominio, se apunta ahí. Se publica con `scripts/publicar-web.sh`.
- **Qué tiene:** el mismo diseño que la app (D-24); el botón detecta Windows o Linux y baja el instalador de la última versión (API de GitHub; si falla, lleva a la página de la versión); el aviso de Windows explicado; FUSE 2 para el AppImage; qué ve el grupo de tus datos; "no afiliado a Valve ni a Steam".
- **Decisión de Gonza:** QuéJugamos es **gratis siempre**, y la página lo dice.
- **Clips en vez de GIFs:** MP4 grabados de la app real con datos de demo (juegos, portadas y precios reales; jugadores inventados), con un cursor que sigue al mouse de verdad (`desktop/e2e/capture`, ver `web/README.md`). Pesan mucho menos que un GIF y se ven nítidos.
- **El link de invitación** (`/unirme/...`) lleva a quien no tiene la app a esta página.

## D-29: Embeddings con un modelo local, sin pgvector, y un puntaje medido con una evaluación offline
- **Fecha:** 17 dic 2026 · **Estado:** vigente
- **Pedido de Gonza:** que las recomendaciones sean "increíbles"; modelo local primero, "si hay presupuesto lo mejoramos".
- **Modelo local:** `bge-small-en-v1.5` (33 M de parámetros, vectores de 384 números) con ONNX Runtime dentro del propio worker. Sin API externa, sin costo por uso y sin que el catálogo salga de la máquina (D-06). Los 4.259 juegos se calculan en unos 100 segundos en CPU. El tokenizador WordPiece está escrito a mano (`WordPieceTokenizer`) para no traer librerías nativas; los textos están en inglés (D-09). Se probó también `all-MiniLM-L6-v2` en un test de sentido común y se puede cambiar con `quejugamos.embeddings.model`, pero **no se comparó con la evaluación**: solo se midió bge.
- **Sin pgvector (se aparta del plan original):** son unos miles de vectores (~6 MB). Se guardan como `REAL[]` en `game_embedding` (V16) y se comparan en memoria; con una caché de 5 minutos en el recomendador. pgvector pide cambiar la imagen de Postgres y no aporta nada a esta escala. Se revisa si el catálogo pasa de unas decenas de miles de juegos.
- **Texto de cada juego:** nombre, géneros, tags (sin los de modo, como en D-14) y descripción corta (o los primeros 1.200 caracteres de la larga). Lo más informativo va primero porque, si se pasa del límite de 256 tokens, se corta el final. El vector se guarda con la huella del texto y del modelo: si cambia la ficha, los tags o el modelo, se rehace solo. Los calcula el worker (`EmbeddingJob`, cada 10 min, hasta 500 por pasada); el recomendador solo lee.
- **El gusto con embeddings:** cada juego que la persona jugó pesa `log(1 + horas)` (×1,5 si es reciente). Un juego nuevo se compara con cada uno de ellos y las similitudes se promedian con más peso a los más parecidos (softmax, temperatura 0,1). Así quien juega cosas muy distintas no queda "en el medio": un juego de granjas se mide contra sus juegos de granjas.
- **El puntaje nuevo:** `0,8 × gusto + 0,2 × popularidad`, con gusto = `0,5 × tags + 0,5 × embeddings` (en grupo, `0,5 × promedio + 0,5 × mínimo`, igual que antes) y popularidad = `ln(1 + reseñas) / ln(1 + 300.000)`. **Se saca la calidad (Wilson) del puntaje**: queda solo como filtro mínimo (500 reseñas y 65% para un juego que nadie tiene). Sin vectores calculados, el motor usa el puntaje de antes.
- **Cómo se eligió: evaluación offline** (`OfflineEvaluation`, `--spring.profiles.active=eval`). A cada persona se le saca un juego que jugó 10 horas o más, se rearma su gusto sin él, y se ve en qué lugar queda entre los candidatos. Se mide contra todo el catálogo y también **solo contra juegos de popularidad parecida**, porque la popularidad sola da 92% de percentil (la gente juega lo conocido) y taparía el gusto. Un empate cuenta como estar detrás. La fórmula medida es el propio motor (`RecommendationEngine.soloScore`), no una copia.
- **Resultados** (74 casos de 3 personas; error estándar de ~3,5 puntos de percentil, así que son evidencia, no prueba):

  | | Contra todo el catálogo | Contra popularidad parecida |
  |---|---|---|
  | Puntaje de antes | percentil 68,3 · top-10 2,7% | percentil 61,5 · top-10 31,1% |
  | Solo tags | 70,6 · 6,8% | 65,6 · 32,4% |
  | Solo embeddings | 72,3 · 8,1% | 65,0 · 40,5% |
  | **Nuevo** | **84,5 · 13,5%** | **67,9 · 41,9%** |
  | Solo popularidad | 92,4 · 0% | 52,3 · 6,8% |

- **Lo que se aprendió:** (1) la calidad por reseñas, usada para ordenar, empeora el resultado (sola, queda en 44%, por debajo del azar); (2) los tags y los embeddings fallan en juegos distintos, por eso la mezcla gana; (3) subir la popularidad por encima de 0,2 casi no mejora el gusto y hace las listas más parecidas entre personas, así que se dejó en 0,2.
- **Límites, dichos de frente:** la muestra es chica (tres personas, dos de las cuentas son de la misma persona); la evaluación mide cuánto se parece una recomendación a lo que alguien ya eligió y jugó, no si le gustaría algo que nunca consideró; los pesos (0,5/0,5/0,2, temperatura 0,1, calibración 0,5 a 0,9) se eligieron con estos mismos datos, así que algo de sobreajuste es posible. La prueba definitiva es la métrica principal (D-19) y "¿Les gustó?" (D-26) con gente real.
- **Revisar cuando:** haya más personas con biblioteca (volver a correr la evaluación), o haya respuestas de "¿Les gustó?" suficientes para ajustar los pesos con ellas (nivel 3).

## D-31: El backend pasa a un VPS de Hetzner, con la misma URL de Funnel
- **Fecha:** 17 dic 2026 · **Estado:** vigente (reemplaza el "dónde corre" de D-25; los servicios y la vuelta atrás siguen igual)
- **Por qué ahora:** D-25 decía pasar a un VPS cuando hubiera gente fuera del grupo. El video de promoción va a traerla, y con la PC apagada la app no andaba.
- **Proveedor:** Hetzner **CX23** (2 vCPU x86, 4 GB, 40 GB) en Falkenstein, US$ 7,09 por mes con la IPv4. 4 GB es el mínimo: la API usa ~370 MB, el worker ~850 MB (modelo de embeddings), más Postgres y Redis. Nuremberg no tenía stock. **Oracle gratis descartado:** en 2026 bajó a la mitad y borra las máquinas "inactivas" (CPU < 20 % en el percentil 95 durante 7 días), que es justo nuestro caso.
- **Misma URL:** las apps instaladas (incluida la de la Store) traen la URL fija. El VPS tomó el nombre de nodo de Tailscale de la PC (`cachyos-x8664`) y la PC pasó a `pc-gonza`, así que `https://cachyos-x8664.tail322502.ts.net:10000` ahora es el VPS y ninguna app cambia. **Dominio propio: más adelante** (pedido de Gonza); cuando llegue, sacar una versión con la URL nueva y dejar la vieja andando un tiempo.
- **Igual que en la PC:** usuario `quejugamos` con servicios de usuario de systemd (linger), mismos `deploy/*.service`, mismas rutas, Postgres y Redis en Docker solo en 127.0.0.1. Detalle en `docs/vps.md`.
- **Seguridad:** firewall con solo el 22 entrante (Funnel sale por Tailscale), SSH solo con clave, actualizaciones automáticas de seguridad.
- **Pendiente:** límite de pedidos por IP (ya lo pedía D-25 al abrirse a más gente) y backups de la base fuera del VPS.

## D-32: Jugando solo, "Nuevos" son los juegos que no tenés
- **Fecha:** 17 dic 2026 · **Estado:** vigente (ajusta D-12 y D-23 para el modo solo)
- **Pedido de Gonza:** con "Nuevos" + "Solo gratis" le aparecían juegos de su biblioteca que casi no jugó. Para una persona, "nuevo" es "no lo tengo".
- **Solo:** "Nuevos" excluye todo lo que tenés; lo que casi no jugaste está en "Ya los tengo". **Grupo:** sigue D-12 (nadie le dedicó más de 2 horas), porque lo que tiene uno sigue siendo nuevo para los demás.

## D-33: Despliegue continuo del backend con GitHub Actions
- **Fecha:** 17 dic 2026 · **Estado:** vigente
- **Pedido de Gonza:** que el backend se despliegue solo al hacer push.
- **Cómo:** `.github/workflows/desplegar.yml` arranca cuando CI termina bien en `main` (con `workflow_run`), arma el JAR y llama a `scripts/desplegar.sh --jar`, con la misma vuelta atrás. También se puede correr a mano desde Actions (con "forzar").
- **Aparte de CI a propósito:** CI cancela la corrida anterior en cada push; un despliegue cortado a la mitad podría dejar el servidor a medias. Este va de a uno y nunca se cancela.
- **No repite ni retrocede:** el VPS anota qué commit corre (`~/.local/share/quejugamos/commit`). Si nada cambió en `backend/` desde ese commit, o si el commit nuevo es más viejo que el que corre, no hace nada.
- **Acceso:** una clave SSH solo para GitHub (secreto `VPS_SSH_KEY`), con `restrict` en el VPS (sin terminal ni reenvíos), y la huella del VPS fijada (`VPS_KNOWN_HOSTS`). Revocarla: borrar la línea `github-actions-deploy` de `~/.ssh/authorized_keys` del usuario `quejugamos`.
- **Límite que ya existía:** la vuelta atrás devuelve el JAR anterior pero no deshace una migración de Flyway.

## D-34: Las versiones nuevas se suben solas a la Microsoft Store
- **Fecha:** 17 dic 2026 · **Estado:** vigente
- **Pedido de Gonza:** no tener que subir el paquete a mano a Partner Center en cada versión. La certificación de Microsoft no le molesta (y no se puede evitar con un paquete MSIX).
- **Cómo:** el job `store-publish` de `desktop-installers.yml`, solo con un tag `desktop-v*` (o sea, con `publicar-version.sh`), baja el `.appx` del job `store` y lo sube con la herramienta oficial (`microsoft/microsoft-store-apppublisher` + `msstore publish -id 9NH7DQHK4ZSS`), que crea la presentación y la manda a certificación.
- **Credenciales:** directorio de Entra ID `QueJugamos.onmicrosoft.com` (creado gratis desde Partner Center y asociado a la cuenta individual; admin `(usuario administrador)`) y la aplicación de Entra `github-actions` con rol Manager. Secretos `STORE_TENANT_ID`, `STORE_SELLER_ID`, `STORE_CLIENT_ID`, `STORE_CLIENT_SECRET`. La key **vence el 17 dic 2028**: antes de esa fecha, Partner Center → User management → Microsoft Entra applications → github-actions → Add new key, y `gh secret set STORE_CLIENT_SECRET`.
- **Cómo se llama a msstore (aprendido el 18 dic con la 0.6.2):** un `.appx` suelto no lo reconoce (solo `.msix`, `.msixbundle` y `.msixupload`) y `-i` espera una carpeta, no un archivo. Va por el camino de Electron: `msstore publish desktop -i <carpeta del .appx> -id 9NH7DQHK4ZSS` (por eso el job hace checkout y setup-node). **Verificado:** la 0.6.2 se subió y quedó mandada a certificación.
- **Reintentar a mano:** Actions → "Instaladores de escritorio" → Run workflow sobre `main` con "subir_a_la_store" (solo si `desktop/` no cambió desde el tag, porque arma el paquete de nuevo).
- **Si falla no frena nada:** el job tiene `continue-on-error`, así que la versión de GitHub sale igual y `publicar-version.sh` avisa que hay que subir el `.appx` a mano.
- **Cuidado:** si se edita a mano en Partner Center una presentación creada por la API, la API ya no la puede tocar. Cambiar ficha o capturas cuando no haya una presentación automática pendiente. `msstore publish` arma la presentación nueva copiando la última publicada.
- **Descartado:** publicar como `.exe` con actualizador propio (sin certificación por versión) pide firmar con un certificado comercial (US$ 150 a 300 por año; la opción barata de Azure es solo para EE. UU. y Canadá).

## D-35: Límite de pedidos por IP
- **Fecha:** 18 dic 2026 · **Estado:** vigente
- **Por qué:** D-25 lo pedía al abrir la app a más gente, y el video ya está publicado.
- **De dónde sale la IP:** todo llega por Tailscale Funnel desde 127.0.0.1, y Funnel agrega la IP real al final de `X-Forwarded-For` (verificado el 17 dic con un servidor de eco). Se toma la **última**, solo si el pedido viene del proxy local; lo anterior lo pudo escribir el cliente (`ClientIp`).
- **Cómo:** un filtro antes de Spring Security (cuenta también lo que llega sin login) con el token bucket de Redis, ahora compartido con el limitador de Steam (`RedisTokenBucket`). Pasado el límite: **429** con `Retry-After` y un ProblemDetail; la app de escritorio ya lo mostraba ("esperá un momento"), así que no hizo falta versión nueva.
- **Límites** (en `application.yml`, `quejugamos.ip-rate-limit`; ráfaga / por minuto): códigos de sala (`/unirme/**` y unirse) 30 / 20; login y tokens 20 / 20; recomendaciones 40 / 30 (la app pide de nuevo en cada clic de filtro); sincronizar biblioteca 5 / 5; el resto 300 / 300 (una sala abierta consulta cada 3 s). `/actuator/health` nunca se limita.
- **Generosos a propósito:** todos los de un mismo wifi comparten IP (8 amigos entrando por el link a una sala hacen ~16 pedidos en un minuto). Contra probar códigos ya había un bloqueo **por usuario** (`RoomService.MAX_FAILED_JOINS`); este es la segunda capa.
- **Si Redis falla, deja pasar** (con un aviso en el log): mejor sin límite un rato que la app caída. Los bloqueos se avisan en el log una vez por minuto por IP y regla.

## D-36: Backup diario de la base a Google Drive
- **Fecha:** 18 dic 2026 · **Estado:** vigente
- **Por qué:** con todo en un solo VPS, si se rompía el servidor o la cuenta de Hetzner se perdían los datos.
- **Elección de Gonza:** Google Drive (gratis, fuera de Hetzner). Descartados: copiar a la PC (solo con la PC prendida) y los backups de Hetzner (mismo proveedor, ~US$ 1,40 por mes).
- **Cómo:** `deploy/quejugamos-backup.sh` con un timer de systemd del usuario `quejugamos` (todos los días a las 4, `Persistent`): `pg_dump -Fc`, lo revisa con `pg_restore --list`, guarda las últimas 7 en `~/backups` y lo sube con rclone a `QueJugamos-backups` en Drive, donde se borran los de más de 14 días. `servidor.sh estado` muestra cuándo llegó el último a Drive.
- **Acceso restringido:** rclone con `drive.file`, solo ve los archivos que sube él, no el resto del Drive. Usa una **app propia de Google Cloud** (proyecto `quejugamos-backups`, publicada en producción para que el permiso no venza a los 7 días): la app compartida de rclone dio `rate_limit_exceeded`. El permiso lo guarda `scripts/autorizar-drive.sh` directo en el VPS, sin mostrarlo.
- **Restaurar:** ver `docs/vps.md`. Probado el 18 dic: la copia bajada de Drive se restauró en una base aparte y dio los mismos conteos que producción.


## D-37: El catálogo del recomendador vive en memoria
- **Fecha:** 18 dic 2026 · **Estado:** vigente
- **Por qué:** la prueba de carga en el VPS dio ~2 recomendaciones por segundo con la CPU al 100 % y 0,8 s por pedido aunque estuviera solo. Medido sobre una copia de producción: de ~515 ms, 356 eran de base, y 276 de esos se iban en la consulta de candidatos (tres subconsultas por cada uno de ~3.000 juegos, la de tags repetida).
- **Cómo:** `RecommendationData` guarda en memoria el catálogo enriquecido (con tags, géneros, precio y requisitos), los ids de los 3.000 populares y la rareza de los tags, por `quejugamos.recommendation.catalog-cache-ttl` (5 min; 0 en los tests). Por pedido solo se lee qué juegos tiene y jugó cada integrante, y el filtro (nuevos / de la biblioteca / populares) se hace en Java. Las consultas que siguen leyendo tags usan un `LATERAL` en vez de dos subconsultas.
- **Costo:** un juego recién cargado o un precio nuevo tardan hasta 5 minutos en entrar a las recomendaciones (igual que los vectores, D-29). Lo que tiene y jugó cada persona se lee siempre al momento. Memoria: unos pocos MB.
- **Verificado:** un test compara el filtro nuevo con la consulta vieja sobre 3.200 juegos al azar y cuatro grupos. Sobre la copia de producción, el jar viejo y el nuevo dieron **las mismas recomendaciones** para los 5 usuarios (listas de 48, juegos nuevos y de la biblioteca).
- **Medición por etapas:** cada recomendación deja una línea en el log con lo que tardó cada etapa (`StageTimer`). Lo que queda es el motor: con bibliotecas grandes la afinidad por embeddings compara cada candidato con cada juego jugado (usuario de 275 juegos: ~480 ms de motor en local).

## D-38: La elección variada del motor, sin recalcular
- **Fecha:** 18 dic 2026 · **Estado:** vigente
- **Por qué:** con el log por etapas (D-37) apareció que la lista larga (la app pide 15, 30 y hasta 48) tardaba ~2,5 s en local, casi todo en `pickDiverse`: para elegir cada juego comparaba los ~2.900 candidatos contra **todos** los ya elegidos (millones de comparaciones de tags con 48).
- **Cómo:** cada candidato lleva su parecido máximo con los elegidos y se actualiza solo contra el último elegido. Mismo resultado (el máximo no depende del orden y se recorre en el mismo orden; `PickDiverseTest` lo compara con el algoritmo viejo en 40 grupos al azar con muchos empates).
- **También:** los vectores de gusto de cada persona van en un solo arreglo y el producto punto usa 4 sumas (`EmbeddingTaste`). Ganó poco (~8 % con 275 juegos); difiere del de antes solo en el orden de las sumas (~1e-15).
- **Verificado sobre la copia de producción:** antes y después dieron las mismas recomendaciones, ítem por ítem, para los 5 usuarios con 3, 15 y 48 juegos, nuevos y de la biblioteca. En local, 48 juegos: de ~2,5 s a 0,19–0,53 s; 15 juegos: de 0,31–0,72 s a 0,11–0,47 s.
- **Queda:** la afinidad por embeddings con bibliotecas grandes (~450 ms en local con 275 juegos jugados). Siguiente idea: guardar la afinidad por usuario hasta su próximo sync. *(Corregido en D-39: esos ~450 ms eran todo el motor, y la mayor parte eran los motivos.)*

## D-39: Motivos solo para los elegidos, y el gusto de cada persona guardado
- **Fecha:** 18 dic 2026 · **Estado:** vigente
- **Por qué:** con bibliotecas grandes el motor seguía tardando ~450 ms (usuario 3, 275 juegos). Se creía que era la afinidad por embeddings (D-38), pero guardarla bajó poco el tiempo: lo que más pesaba eran los motivos. Para escribir "Parecido a X" se compara cada candidato con cada juego jugado (~2.900 × ~200 comparaciones de tags), y eso se hacía con todos los candidatos aunque se muestren 15.
- **Cómo:**
  - El motor ordena y elige sin armar motivos, y después los arma solo para los elegidos, con la misma cuenta (`LazyReasonsTest` lo compara con el camino viejo).
  - `TasteCache` guarda el gusto con embeddings de cada persona (hasta 100) y la afinidad de cada juego ya medido. No hace falta avisarle del sync: cada pedido arma el gusto, que es barato, y lo compara con el guardado (mismos juegos y pesos, mismos vectores). Si algo cambió, lo arma de nuevo.
  - Los vectores ahora siguen siendo el mismo objeto mientras la tabla no cambie: cada 5 minutos se mira la cuenta y el último `created_at`.
- **Verificado sobre la copia de producción** (promedio de 10 pedidos), con 15 de 15 respuestas idénticas a producción (juegos, puntajes y motivos) para los 5 usuarios con 15 y 48 juegos, nuevos y de la biblioteca:

  | Usuario 3, 15 juegos | Tiempo |
  |---|---|
  | Antes | 473 ms |
  | Solo motivos | 193 ms |
  | Motivos + gusto guardado | 97 ms |

  Con 48 juegos: 538 → 174 ms. El resto de los usuarios: 72–120 ms con 15 juegos.


## D-40: Un sync con el perfil privado no arranca el enfriamiento de 6 h
- **Fecha:** 19 dic 2026 · **Estado:** vigente
- **Por qué:** un amigo entró con la cuenta privada y tocó "Sincronizar". Steam respondió privado, pero igual se grabó `last_synced_at` y arrancaron las 6 h de espera: cuando puso el perfil público no pudo volver a sincronizar. Bloquear el botón cuando la cuenta figura privada no sirve, porque el backend solo sabe lo que respondió Steam la última vez y nunca volvería a preguntar.
- **Cómo:**
  - `linked_account.last_attempted_at` (V17) cuenta todos los intentos; `last_synced_at` solo los que trajeron datos (la migración lo borra en las cuentas que estaban privadas).
  - El pedido espera hasta lo último entre `last_synced_at + 6 h` y `last_attempted_at + 1 min` (`quejugamos.library.private-retry-cooldown`). Ese minuto evita el spam a Steam.
  - El seguimiento diario mira `last_attempted_at`, para no reintentar una cuenta privada en cada pasada.
  - App: el aviso de perfil privado sale también si hay juegos guardados de antes, y después de sincronizar se vuelve a pedir `me` para saber si sigue privado.

## D-41: Los motivos hablan de lo central del juego ("efecto Vampires")
- **Fecha:** 22 dic 2026 · **Estado:** vigente
- **Lo medido primero** (copia de producción en una base local aparte, 7 personas con biblioteca, 48 recomendaciones cada una): en el **ranking**, el efecto de D-14 ya no estaba. Bloodlines pasó del puesto 115 al 478 (de 2.121) para Gonza, y a más de 1.500 para el resto; en ninguna de las 336 recomendaciones los tags tiraban mucho más que los embeddings. Lo que quedaba eran los **motivos**, que seguían saliendo solo de los tags.
- **"Parecido a X" con embeddings:** si el candidato tiene vector, se nombra el juego jugado (2 h o más, sin software) con mayor similitud coseno, desde **0,8** (`Reasons.SIMILAR_GAME_EMBEDDING_THRESHOLD`). Sin vector, por tags como antes. Con datos reales se fueron "Broforce → Sonic Mania" y "Portal 2 → Chained Together"; quedan bien "Silksong → Hollow Knight", "Sons Of The Forest → The Forest". El 0,8 se eligió mirando esas listas: con 0,82 se perdían pares buenos (CS2D → Counter-Strike 2, 0,81).
- **"Tiene lo que más jugás" solo con tags centrales:** el tag tiene que tener al menos **30%** de los votos del tag principal del juego (`Reasons.CORE_TAG_SHARE`), con **votos crudos**, no con el peso por rareza, que justamente infla los tags raros. Se ordenan por gusto × peso en el juego. Ejemplo real: Rust decía "FPS, Shooter, Survival" con FPS en 26% y Shooter en 21%; ahora dice "Survival". Para eso `Candidate` lleva `rawTags` (los mismos votos con los que se arman los estilos).
- **No cambia:** el puntaje ni el orden, solo el texto de los motivos. No hace falta versión nueva de la app.
- **Límite:** un tag central puede seguir siendo genérico ("Action"); eso es del perfil de gusto, no de esta decisión.

## D-42: "Tiene lo que más jugás" sin tags genéricos y con el juego de donde sale el gusto
- **Fecha:** 22 dic 2026 · **Estado:** vigente
- **Problema (pedido de Gonza: "algo más personalizado"):** el motivo decía "Action", "Indie" o "Adventure". En el catálogo de producción esos tags están en el 44-45% de los juegos (Casual 38%, Strategy 24%, First-Person 21%): casi todo lo que alguien juega los tiene, así que pesan mucho en su gusto y no dicen nada. En una copia de producción, 208 de 336 motivos tenían alguno.
- **Tags genéricos afuera:** un tag que está en más del 20% del catálogo (`TagRarity.BROAD_SHARE`, `TagRarity.broad`) no se nombra. Con menos de 200 juegos con tags (tests, catálogo recién cargado) ninguno es genérico, como antes. Si no queda ningún tag que diga algo, no hay motivo de tags: la tarjeta tiene otros.
- **Orden:** gusto × peso del tag en el juego × rareza. "Grand Strategy, 4X" en vez de "Grand Strategy, Strategy, 4X".
- **El juego de donde sale el gusto:** "Tiene lo que más jugás: Action Roguelike, Looter Shooter, como en Vampire Survivors (47 horas)"; en grupo, "…, como en Hollow Knight, que Juan jugó 480 horas". Si ya hay "Parecido a X", va sin juego para no repetir.
  - El juego tiene que tener alguno de esos tags como **central por votos crudos** (30%, como D-41). Con el peso por rareza, "Trading" (un detalle de Counter-Strike 2) lo volvía el ancla de Supermarket Simulator. Por eso `OwnedGameStats` lleva `rawTags`, como `Candidate`.
  - De esos, el **más parecido al candidato por embeddings**, desde **0,7** (`Reasons.ANCHOR_EMBEDDING_FLOOR`). Por horas solas salía "Warframe … como en IOSoccer (1.542 horas)". Sin vectores, por horas × cuánto tiene de esos tags.
  - El 0,7 se eligió comparando con datos reales: con 0,75 los motivos con juego bajaban de 180 a 88 de 336 y seguían los dudosos (Elite Dangerous → Terraria), porque los embeddings sí los ven parecidos.
- **No cambia:** el puntaje ni el orden. La rareza llega a los motivos por `Scoring` y el servicio pasa la del catálogo (`RecommendationData.rarity()`, ya en memoria).
- **Límite:** algunas anclas siguen siendo discutibles (Portal 2 → Geometry Dash). La prueba real es si la gente marca "¿Les gustó?" (D-26).


## D-43: Las fichas que pide más gente van primero, y se cargan de antemano 10.000 juegos
- **Fecha:** 22 dic 2026 · **Estado:** vigente
- **Lo medido primero:** simulación de 600 altas en 3,6 minutos (perfil `sim`, `sim/SimSteam.java` y `sim/SimRunner.java`): Steam falso con bibliotecas de tamaño realista (mediana 60), 35% de juegos fuera del catálogo y los límites de pedidos reales. Corre contra una copia de producción en una base `qj_sim*` y se niega a correr en otra. Las bibliotecas tardaron 17 min en total (p50 6,5 min), pero en 90 min solo **32 de 600** usuarios tenían el 80% de sus juegos con ficha y tags: la cola de fichas llegó a ~8.250 y la tienda de Steam da una cada 2 s. La cola atendía por orden de llegada, así que un juego que traían 300 personas esperaba detrás de uno que traía una.
- **Demanda en la cola:** `sync_job.demand` (V18). Si un juego ya está en la cola y otro usuario lo trae, se le suma 1 en vez de ignorarlo, y la cola atiende por prioridad y después por demanda (`ORDER BY priority, demand DESC, run_after, id`). La prioridad sigue pesando más: una biblioteca nunca queda atrás de una ficha.
- **Bug que apareció al escribir los tests:** un juego encolado por el barrido (prioridad 6) seguía en 6 cuando lo necesitaba un usuario (3). Ahora toma la prioridad más urgente de las dos.
- **Resultado, misma simulación:** **586 de 600** con el 80% de sus fichas (p50 20 min, p90 33 min). La cola es igual de larga (mismo límite de Steam); lo que cambió es que sale primero lo que comparte más gente.
- **Carga previa de 3.000 a 10.000 juegos** (la fuente cambió en D-49) (`catalog-seed-pages: 10`): de los juegos de los 7 usuarios reales, el 21% estaba fuera de los 3.000 con más dueños. Con 20.000 las recomendaciones tardaban ~45% más en local (6.500 juegos: 150-200 ms; 19.400: 215-275 ms, 15 juegos por pedido), por eso 10.000. Los nuevos los enriquece el barrido (prioridad 6, 200 cada 10 min), que no frena a nadie. Para subir a 20.000 primero habría que achicar los candidatos del motor.
- **Corrección (23 dic 2026):** en producción la carga de las páginas 2 a 9 no se completó: el catálogo seguía en 6.481. SteamSpy, con su base saturada, contesta 200 con el texto "Connection failed: Too many connections" en vez de JSON; se tomaba como error inesperado y los 5 intentos se gastaban en unos 8 minutos, hasta el día siguiente. Ahora es un error reintentable que guarda lo que contestó, y cada tipo de trabajo puede tener su `RetryPolicy`: la carga del catálogo prueba hasta 48 veces, cada media hora como máximo (casi un día). El resto sigue con 5.
- **Límite:** para 10.000 altas juntas el cuello sigue siendo Steam: el último vería su biblioteca a las ~4-5 h. Lo siguiente: pedir solo la biblioteca en el alta (perfil y amigos después) y avisar en la app "estás en la fila".

## D-44: Avisos al celular cuando algo se rompe
- **Fecha:** 23 dic 2026 · **Estado:** vigente
- **Problema:** la carga previa del catálogo (D-43) falló en producción y solo se descubrió entrando a mirar.
- **Avisos del worker (`alerting/`):** cada 10 minutos revisa tres cosas y avisa por **ntfy** una vez cuando aparece el problema y otra cuando se resuelve: trabajos fallidos (por tipo, según cómo terminaron la última vez), bibliotecas que alguien espera hace más de 15 minutos, y backup de más de 26 horas. Lo ya avisado se guarda en Redis, así un reinicio no repite mensajes; si ntfy no responde, reintenta en la revisión siguiente.
- **Privacidad:** ntfy es un servicio externo. Los avisos llevan tipos y cantidades; de los errores se sacan las direcciones (pueden llevar claves) y los números largos (Steam IDs). El canal es un secreto y está solo en `servicio.env` del VPS.
- **Si se cae todo:** un servidor caído no puede avisar. `deploy/quejugamos-latido.sh` le manda una señal a **healthchecks.io** cada 5 minutos solo si la dirección pública responde y el worker revisó hace menos de 25 minutos; si la señal falta, avisan ellos.
- **Por qué la señal no sale del worker:** desde el VPS el nombre público se resuelve a la red de Tailscale y no pasa por el Funnel, así que daría bien con el acceso público cortado. El script pide la IP pública a un DNS de afuera y entra por ahí.
- **Corrección (29 dic 2026):** el script probaba una sola IP del Funnel y avisaba caída total si esa entrada de Tailscale fallaba (ese día una rechazaba todas las conexiones y las otras dos andaban). Ahora prueba todas, alcanza con que responda una y anota el error de las que fallan.
- **Alternativas:** Prometheus con Alertmanager es más completo, pero corre en el mismo servidor que se puede caer. Las métricas (Micrometer y Grafana) son el paso siguiente, para ver tendencias y no para enterarse.

## D-45: Métricas con Prometheus y Grafana
- **Fecha:** 23 dic 2026 · **Estado:** vigente
- **Para qué:** los avisos (D-44) dicen que algo se rompió; las métricas muestran cómo viene andando (tiempos, cola, APIs externas).
- **Qué se mide:** pedidos y tiempos por endpoint, etapas de cada recomendación (las del log), cómo termina cada trabajo de la cola, cuántos esperan y hace cuánto, pedidos a Steam, SteamSpy y dolarapi, memoria y conexiones.
- **Un servidor HTTP mínimo en 127.0.0.1 (`observability/MetricsServer`) en vez del puerto de administración de Actuator.** El Funnel publica todo lo que atiende el puerto de la API, así que las métricas no pueden ir ahí. El puerto aparte de Actuator se lleva también `/actuator/health`, que usan la app, el despliegue y la señal de vida, y el worker no tiene servidor web. Así los dos procesos funcionan igual y no hay opción de abrirlo a internet.
- **Las APIs externas se miden en cada fuente (`ExternalCalls`) y no en el cliente HTTP:** SteamSpy saturado contesta 200 con un texto de error; para HTTP salió bien. Etiquetas siempre fijas: nunca una URL (lleva la clave de Steam) ni un Steam ID. Hay un test que lo revisa.
- **Percentiles con pocos tramos fijos** (50 ms a 5 s) en vez del histograma completo de Micrometer (unas 70 series por endpoint). Contra: por debajo de 50 ms el percentil es aproximado.
- **La cola se consulta cada 15 segundos en el worker**, no en cada lectura de Prometheus; si la base falla, los valores quedan vacíos en vez de viejos.
- **Prometheus y Grafana en el mismo VPS**, en su propio Compose, con límite de memoria (256 y 400 MB) y 30 días o 2 GB de datos. Si se cae el servidor no hay métricas: para eso están los avisos de D-44, que salen de afuera. Grafana se ve solo por Tailscale (`tailscale serve`, sin Funnel) y con contraseña.
- **El tablero sale del repo** (`deploy/metricas/generar-tablero.py`); lo que se toque en la pantalla no se guarda.

## D-46: Borrar mi cuenta, en el momento y sin rastros
- **Fecha:** 23 dic 2026 · **Estado:** vigente
- **Antes:** había que escribir un mail y se hacía a mano en hasta 30 días.
- **`DELETE /api/v1/me` borra de verdad y en una sola transacción** (`account/AccountDeletionService`), sin marcar la cuenta como borrada ni esperar días. Contra: no hay arrepentimiento; por eso la app pide escribir BORRAR. No recibe ningún id: siempre es la cuenta de la sesión.
- **Las claves foráneas borran casi todo en cascada; a mano va lo que ellas no ven:**
  - **Salas propias:** pasan al integrante más antiguo. Si no queda nadie, se cierran.
  - **Recomendaciones que pidió otro:** el resultado guardado (JSON) lleva nombres y horas. Se saca a la persona y quedan los juegos y el elegido. Los motivos se vacían enteros: son texto y pueden nombrarla. Las que pidió esa persona se borran para todos.
  - **Cola:** se saca su sincronización. Si no, fallaría y daría un aviso falso (D-44).
  - **Listas de amigos de otros:** se saca su Steam ID, aunque vuelve si un amigo sincroniza, porque es la lista pública de ese amigo. Está dicho en la política.
- **El token de acceso deja de servir al instante:** dura 15 minutos y es autónomo, así que en cada pedido se mira que la cuenta exista (una búsqueda por clave primaria). Alternativa descartada: una lista de tokens anulados en Redis, que habría que mantener y puede perderse. Un token de una cuenta que no existe ahora da 401 y no 404.
- **Límite de intentos:** alcanza el general por IP (D-35); la segunda vez ya no hay cuenta.
- **Backups:** siguen teniendo los datos hasta 14 días. Está dicho en la política.
- **El test que importa recorre todas las tablas del esquema** buscando a la persona borrada, así una tabla nueva que se olvide de borrar lo hace fallar.

## D-47: Los filtros son de la sala
- **Fecha:** 24 dic 2026 · **Estado:** vigente
- **Antes:** cada uno tenía sus filtros y no sabía con cuáles había pedido el otro.
- **Ahora:** `PUT /api/v1/rooms/{id}/filters` los guarda en la sala (V19: JSON, número de versión y quién los cambió) y viajan en la consulta de cada 3 segundos (D-15). La app muestra "Juan eligió Roguelike". Si dos cambian a la vez, queda el último.
- **Mi cambio se ve al instante** y se manda a los 350 ms, junto con los toques que sigan. Mientras tengo algo sin mandar, lo que llega no lo pisa; la versión evita que una respuesta vieja lo vuelva atrás.
- **"Recomendar" manda los filtros que se ven en pantalla**, después de guardarlos, en vez de leer los de la sala: si otro los cambió hace un segundo, el resultado corresponde a lo que la persona estaba viendo. Además las apps viejas, que no conocen los compartidos, siguen andando.
- **Límite:** quien tenga una versión anterior a la 0.8.0 no ve ni comparte los filtros.

## D-48: La primera biblioteca, primero y con explicación
- **Fecha:** 24 dic 2026 · **Estado:** vigente
- **Problema:** 3 de las 11 cuentas de producción tienen el perfil de Steam privado y nunca cargaron un juego. La app lo decía solo en "Juegos"; en "Vos" mostraba recomendaciones genéricas sin explicar nada.
- **Guía de perfil privado:** pasos con una demostración animada de qué tocar, un botón que abre la página de privacidad de Steam y detección automática: al abrir la app, al volver a la ventana y cada 20 segundos durante 10 minutos. La espera entre intentos con perfil privado baja de 60 a 15 segundos.
- **La primera vez se espera la biblioteca** en vez de mostrar juegos genéricos y cambiarlos a los segundos. Con más de 30 personas adelante se recomienda igual y se dice el lugar en la fila (`GET /me/library/sync`). El tiempo es aproximado: Steam deja una biblioteca por segundo.
- **Perfil y amigos pasan a ser trabajos aparte** (`PROFILE_SYNC`, `FRIENDS_SYNC`, prioridad 2). Usaban el mismo cupo de Steam dentro de la sincronización: cada alta gastaba tres pedidos y las bibliotecas salían tres veces más lento con gente esperando. Además ahora se reintentan; antes, si fallaban, quedaban para la próxima sincronización.
- **Pedir algo que ya estaba en la cola le sube la prioridad:** quien toca "Sincronizar" ya no espera detrás de su propio refresco de fondo.
- **Errores encontrados al probarlo:** sin llavero del sistema, volver a pedir los datos de la sesión la cerraba; y elegir los 20 estilos a la vez daba error, porque el servidor aceptaba 19.
- **Nombres de las opciones:** confirmados por Gonza en su cuenta (Editar perfil → Configuración de privacidad); la demostración los muestra también en inglés. La lista de amigos se pide además para "Gente para invitar" (D-27), pero no hace falta para seguir.
- **Sin verificar:** la detección con una cuenta privada real.

## D-49: El catálogo se llena con los más vendidos de Steam, no con SteamSpy
- **Fecha:** 26 dic 2026 · **Estado:** reemplaza la carga previa de D-43; SteamSpy sigue dando tags, reseñas y dueños juego por juego.
- **Problema:** la carga de SteamSpy no fallaba por una saturación pasajera, como se creyó el 23 dic. Las páginas 0 y 1 andaban siempre y de la 2 a la 9 fallaban siempre desde el 22 dic (también desde otra IP), así que reintentar no servía. Además la página 1 ya no venía por cantidad de dueños: 392 de sus 864 juegos tenían menos de 20.000. Entraban unos 400 juegos casi desconocidos por día y faltaban los nuevos conocidos (Moon Sweepers, con 2 millones de copias).
- **Medido el 26 dic:** faltaban 26 de los 100 más vendidos y, tomando 100 de cada 500, más de la mitad de los primeros 3.000.
- **Fuente nueva:** el buscador de la tienda (`/search/results`, filtro `topsellers`, solo la categoría Juegos), detrás de `TopSellersSource`. Da el id y el nombre; la ficha, los tags y los dueños los trae después el barrido, como a cualquier juego.
- **Cuánto:** 30 páginas de 100 por día. Suma unos 1.700 juegos y deja el catálogo cerca de los 10.000 de D-43. El listado completo (6.918) lo llevaría a unos 13.000.
- **Cupo:** comparte el de las fichas (un pedido cada 2 segundos), porque es el mismo sitio.
- **Riesgo:** no está documentado y las filas vienen en HTML. Si Steam cambia el formato, una página sin juegos reconocibles cuenta como falla y termina en un aviso (D-44), no en una carga vacía en silencio.
- **Límite:** los más vendidos cambian con las ofertas. Lo que ya está en el catálogo no se saca, así que con los meses va a pasar los 10.000: mirar el tiempo de las recomendaciones en Grafana.

## D-50: Elegir juegos que te gustan, para quien no tiene horas en Steam
- **Fecha:** 26 dic 2026 · **Estado:** vigente
- **Problema:** 4 de las 13 cuentas de producción no tienen ningún juego cargado (3 con el perfil privado y 1 pública con cero juegos). El gusto salía solo de las horas, así que recibían recomendaciones genéricas.
- **Ahora pueden elegir de 3 a 10 juegos** (`PUT /me/favorites`; una lista vacía los borra). Hay un buscador sobre nuestro catálogo, sin llamar a Steam, y 24 sugerencias: de los 300 juegos con más dueños, los de más reseñas, sin que más de 3 compartan alguno de sus 5 tags principales. Con hasta 2 por tag principal, en el catálogo real salían casi todos shooters y juegos de acción.
- **Tabla aparte (`user_favorite_game`), no `library_entry`:** que te guste un juego no quiere decir que lo tengas. Si no, el grupo diría "Lo tienen todos" de un juego que nadie tiene.
- **Cada favorito pesa como un juego de 20 horas**, todos por igual. Es un número elegido, no medido, y solo importa frente a los pocos juegos con horas que tenga la persona. Nunca se muestra: los motivos dicen "Porque te gusta Hades". Si además lo jugó más que eso, valen sus horas.
- **Dejan de contar con 3 juegos de más de 2 horas:** desde ahí el gusto sale solo de Steam. No se borran.
- **Cuentan también en grupo**, así quien tiene el perfil privado suma su gusto. El grupo puede ver en un motivo qué juego eligió; está dicho en la política de privacidad.
- **Un favorito no se recomienda como juego nuevo**, tampoco en un grupo donde alguien lo eligió: ya lo conoce.
- **La app se lo pide solo a quien no tiene ninguna hora jugada** (`needed`). Con el perfil privado va debajo de la guía de D-48, como "Mientras tanto". Después de elegir, o con "Ahora no", queda una línea en "Vos" para cambiarlos, mientras sigan contando (`active`). "Ahora no" se recuerda por cuenta en esa PC.
- **Con un servidor que todavía no lo tenga**, la app no muestra nada nuevo: se puede publicar en cualquier orden.
- **Límite:** son 4 cuentas. Va a ser una señal, no una prueba.
