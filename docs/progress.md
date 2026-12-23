# Progreso

## 23 dic 2026: la carga previa del catálogo aguanta las caídas de SteamSpy

**Hecho**
- Arreglado el fallo que dejaba el catálogo en 6.481 juegos en vez de unos 10.000 (ver la corrección en D-43): respuesta que no es JSON tratada como caída, y reintentos durante casi un día para `CATALOG_SEED`. 699 tests.
- **Avisos al celular (D-44):** el worker avisa por ntfy si hay trabajos fallidos, bibliotecas demoradas o un backup atrasado; un script aparte manda una señal a healthchecks.io para enterarse si se cae todo.

**Pendiente**
- Confirmar que entren las páginas 2 a 9 del catálogo; si SteamSpy sigue saturado, buscar otra fuente.
- Métricas con Micrometer, Prometheus y Grafana.

## 22 dic 2026: la cola de fichas atiende por demanda (D-43)

**Hecho**
- Simulación de altas (perfil `sim`): 600 usuarios falsos en 3,6 min contra una copia de producción, con los límites reales de Steam y sin llamar a ningún sitio. Antes del cambio, en 90 min solo 32 de 600 tenían el 80% de sus juegos con datos; después, 586 (p50 20 min).
- `sync_job.demand` (V18): los juegos que trae más gente pasan adelante. Un juego encolado por el barrido sube de prioridad si lo necesita un usuario (bug encontrado con un test).
- Carga previa de los 10.000 juegos con más dueños (antes 3.000). 20.000 se descartó: recomendaciones ~45% más lentas.
- 694 tests pasando.

**Sin verificar:** la simulación usa un Steam falso; el reparto de juegos raros (35%) es una suposición (con los 7 usuarios reales, 21% fuera del top 3.000).

**Siguiente:** en el alta pedir solo la biblioteca; "estás en la fila" en la app; filtros de sala compartidos; botón "no me interesa".

## 22 dic 2026: motivos sin tags genéricos y con tu juego (D-42)

- **Pedido de Gonza:** que "Tiene lo que más jugás" no diga "Action" y sea más personal.
- **Hecho:** los tags que están en más del 20% del catálogo no se nombran, va primero lo raro, y el motivo dice de qué juego tuyo sale el gusto ("…, como en Vampire Survivors (47 horas)"), elegido por tags centrales y parecido por embeddings. Detalle en D-42.
- **Con datos reales** (copia de producción, borrada al terminar): de 336 motivos, antes 208 tenían algún tag genérico; ahora 180 nombran un juego y 77 no tienen motivo de tags (tienen los otros).
- **Tests:** 691 pasando (8 nuevos en `GenericTagReasonsTest` y `TagRarityTest`; los del ancla fallaban con la lógica anterior).

## 22 dic 2026: motivos con lo central del juego (D-41, "efecto Vampires")

- **Medido antes de tocar:** con los embeddings (D-29), el efecto "Vampires" ya no estaba en el ranking (Bloodlines del puesto 115 al 478 para Gonza). Seguía en los motivos.
- **Arreglo:** "Parecido a X" compara por embeddings (desde 0,8) y "Tiene lo que más jugás" solo nombra tags con 30% o más de los votos del principal. Detalle y ejemplos en D-41.
- **Tests:** 683 pasando (6 nuevos en `CoreReasonsTest`, 4 de ellos fallaban antes del arreglo). Se volvió a correr sobre la copia real para comparar los motivos; la copia se borró al terminar.
- **Confirmado por Gonza:** el link de invitación `quejugamos://` abre la app al tocarlo en el navegador.
- **Store:** Microsoft procesó la v0.6.3 el 20 dic (mail de Partner Center): ya está publicada.
- Hoy hay 10 usuarios.

## 21 dic 2026: app v0.6.3 publicada

- **v0.6.3:** aviso de perfil privado en la biblioteca, también con juegos guardados, y se refresca si sigue privado después de sincronizar (la parte de la app de D-40).
- **Store:** `store-publish` la subió sola el 20 dic, sin reintento a mano (primera vez que D-34 anda de punta a punta). Queda en certificación.
- **GitHub:** `publicar-version.sh` se cortó mientras esperaba los instaladores y no llegó a crear el release. Se completó a mano el 21 dic con los instaladores del run 50582921657 (`gh run download` + `gh release create`). Verificado: el `latest.yml` público dice 0.6.3.
- Hoy hay 9 usuarios.

## 19 dic 2026: sincronizar con el perfil privado ya no bloquea 6 h (D-40)

- **Bug reportado por un amigo:** sincronizó con la cuenta privada, la puso pública y quedó 6 h sin poder sincronizar. Destrabado a mano en producción (cuenta 7, `last_synced_at = NULL`).
- **Arreglo:** un intento con perfil privado solo pide 1 minuto de espera; las 6 h cuentan desde el último sync con datos. El seguimiento diario usa `last_attempted_at`.
- **App (sale en la próxima versión):** aviso de perfil privado también con juegos guardados, y se refresca si sigue privado después de sincronizar.
- Hoy hay 7 usuarios (6 y 7 nuevos, 19 dic).

## 18 dic 2026: app v0.6.2 y primera subida automática a la Store (D-34)

- **v0.6.2 publicada:** filtro Incrementales y se pueden elegir todos los estilos a la vez. Las apps de GitHub (`.exe` y AppImage) la bajan solas.
- **Store:** la primera corrida de `store-publish` falló dos veces por cómo se llamaba a `msstore` (detalle en D-34). Arreglado, y reintentado a mano sobre `main` (`desktop/` igual al tag): la presentación con `QueJugamos-Store-0.6.2.appx` quedó mandada a certificación.
- **Falta ver:** el mail de aprobación de Microsoft, y que la próxima versión suba sola sin reintento.

## 18 dic 2026: verificaciones pendientes confirmadas por Gonza

- **Probado en uso real:** instalar desde la Store en Windows, la actualización sola de la app instalada (`.exe` y AppImage), login con Steam y recomendaciones contra el VPS, y recomendaciones de grupo con embeddings en salas reales (44 en producción).
- **Sigue sin probar:** que el link de invitación `quejugamos://` abra la app al tocarlo en el navegador (Windows y Linux). *(Probado por Gonza el 22 dic.)*

## 18 dic 2026: recomendaciones rápidas también con bibliotecas grandes (D-39)

- **Motivos solo para los elegidos:** se armaban los motivos ("Parecido a X") para los ~2.900 candidatos y no solo para los que se muestran.
- **Gusto con embeddings guardado por persona** hasta que cambie su biblioteca o los vectores.
- **Resultado:** usuario 3 (275 juegos), 15 juegos: de 473 a 97 ms en local. Respuestas idénticas a producción.
- **Corrección de D-38:** no era la afinidad por embeddings lo que tardaba ~450 ms. Era todo el motor, y la mayor parte eran los motivos.
- **Backend:** 672 tests.

## 18 dic 2026: lista larga de recomendaciones más rápida (D-38)

- El log por etapas mostró que la lista larga (15/30/48) se iba en `pickDiverse`. Ahora lleva el parecido máximo de cada candidato y no recalcula: con 48, de ~2,5 s a 0,2–0,5 s en local; con 15, de 0,3–0,7 s a 0,1–0,5 s. Mismas recomendaciones (comparadas ítem por ítem con los 5 usuarios).
- Producto punto de embeddings más rápido: ganancia chica (~8 %).
- Backend: 663 tests.

## 18 dic 2026: recomendaciones más rápidas (D-37)

- **Prueba de carga en el VPS:** ~2 recomendaciones por segundo como techo, por CPU (tabla en `docs/vps.md`).
- **Medido por etapas** sobre una copia del backup en una base local aparte (`quejugamos_perf`): la base se llevaba ~356 de ~515 ms. El perfilador de Java (async-profiler) no se pudo usar: lo bloqueó el control de permisos.
- **Arreglo (D-37):** catálogo y rareza de tags en memoria 5 min, filtro por usuario en Java, tags con `LATERAL`, y una línea de log con el tiempo de cada etapa.
- **Resultado en local** (promedio de 10 pedidos, mismos datos): usuario 1 de 492 a 94 ms; usuario 3 (275 juegos) de 886 a 510 ms; el resto, de 515–703 a 129–286 ms. Recomendaciones idénticas a las de antes para los 5 usuarios.
- **En el VPS** (desplegado por el CD): de ~2 a ~17–18 recomendaciones por segundo; p95 con 8 simultáneos de 4,64 s a 0,52 s.
- **Queda:** el motor con bibliotecas grandes (~480 ms en local para 275 juegos). Plan aparte.
- Backend: 660 tests.

## 18 dic 2026: backups diarios a Google Drive (D-36)

- Timer en el VPS a las 4: `pg_dump`, verificación, 7 copias locales y subida a Drive (14 días), con rclone y acceso `drive.file`.
- La app compartida de rclone dio `rate_limit_exceeded`: Gonza creó una app propia en Google Cloud (`quejugamos-backups`) y la autorizó con `scripts/autorizar-drive.sh` (el permiso va directo al VPS).
- **Verificado:** el backup completo corrió (14 MB en Drive); la copia **bajada de Drive** se restauró en una base aparte y dio los mismos conteos que producción (5 usuarios, 503 entradas de biblioteca, 510 registros de horas, 4744 juegos).
- **Límite por IP (D-35) verificado en producción:** 45 pedidos simultáneos a `/unirme` desde afuera: 17 pasaron y 28 recibieron 429 con `Retry-After`. Lo desplegó el CD solo (primer despliegue automático con cambios de backend).

## 18 dic 2026: límite de pedidos por IP (D-35)

- Filtro con token bucket en Redis, por IP real (último valor de `X-Forwarded-For` que pone Funnel). 429 + `Retry-After`; la app ya lo manejaba.
- Tests: `ClientIpTest` (Funnel, cabecera falsa, sin proxy), `IpRateLimitFilterTest` (reglas, 429, salud, Redis caído, apagado) e `IpRateLimitTest` (Redis real). Con el filtro apagado, los de límite fallan (comprobado). Backend: 650 pasando.
- Ajuste en el camino: 10 por minuto para códigos de sala cortaba un test real (dos usuarios en la misma IP); se subió a 30 / 20 pensando en grupos en el mismo wifi.
- El limitador de Steam del worker ahora usa el mismo `RedisTokenBucket` (mismas claves y campos en Redis).

## 17 dic 2026: subida automática a la Microsoft Store (D-34)

- Gonza creó el directorio de Entra ID desde Partner Center (anduvo con la cuenta individual) y la aplicación `github-actions` (Manager). Los cuatro secretos `STORE_*` están en GitHub.
- **Verificado:** con esas credenciales se pidió un token y se leyó la app por la API de la Store (`9NH7DQHK4ZSS`, "QuéJugamos", con la presentación publicada y ninguna pendiente).
- **No verificado todavía:** el job `store-publish` de punta a punta (sale con la próxima `publicar-version.sh`). Si falla, la versión de GitHub sale igual y el script avisa que hay que subirlo a mano.

## 17 dic 2026: despliegue continuo del backend (D-33)

- Workflow "Desplegar backend": cuando CI pasa en `main`, despliega al VPS si cambió `backend/` desde el commit que corre allá.
- **Verificado:** (1) el push eef7a75 (solo scripts y docs) llegó, vio que nada cambió en `backend/` y no desplegó; (2) corrido a mano con "forzar", armó el JAR en GitHub, desplegó y la salud pública dio `UP`; `servidor.sh estado` muestra el commit `eef7a756da96`.
- Todavía no pasó un push real con cambios de backend (va a ser el primero que llegue).

## 17 dic 2026: jugando solo, "Nuevos" ya no trae lo que tenés

- **Bug que vio Gonza:** con "Nuevos" + "Solo gratis" aparecían Rainbow Six, ARK y Crab Game, que ya tiene. No era un error de cálculo: "Nuevos" quería decir "menos de 2 horas jugadas" (D-12), y lo que ya tenés pasa el filtro de precio porque no se paga. Con pocos gratis buenos que no tenga, su biblioteca sin jugar llenaba los primeros lugares.
- **Cambio (pedido de Gonza):** jugando solo, "Nuevos" son los juegos que **no tenés**; los que tenés y casi no jugaste aparecen en "Ya los tengo" (con "Ya lo tenés y casi no lo jugaste"). **En grupo no cambia:** que uno lo tenga no lo hace menos nuevo para el resto.
- Tests: 3 nuevos en `OwnershipFilterTest` (fallaban antes del arreglo, uno es el caso del bug) y 2 de `RecommendationEngineTest` ajustados. Backend: 637 pasando. Desplegado al VPS; la app no necesita versión nueva.

## 17 dic 2026: el backend se mudó a un VPS (D-31)

- **Hetzner CX23** en Falkenstein (US$ 7,09 por mes). La URL pública **no cambió**: el VPS tomó el nombre de Tailscale de la PC (`cachyos-x8664`) y la PC pasó a `pc-gonza`. Ninguna app instalada necesita versión nueva.
- Servidor: usuario `quejugamos`, firewall con solo SSH, SSH solo con clave, swap 2 GB, Docker, Java 21, Tailscale. Detalle y cómo volver atrás: `docs/vps.md`.
- Base copiada con el backend de la PC apagado: mismos conteos en los dos lados (4 usuarios, 396 entradas de biblioteca, 403 registros de horas, 16 migraciones).
- **Verificado por internet** (DNS público, no por la tailnet): salud `UP`, `/api/v1/me` da 401 sin token, `/unirme/ABC234` devuelve la página con `quejugamos://join/ABC234`. Memoria en uso: 1,3 GB de 3,7.
- `desplegar.sh` ahora compila en la PC y sube al VPS por SSH; probado con el JAR actual (~50 s) y con un **JAR roto**: volvió solo a la versión anterior en 36 s. `servidor.sh` maneja el VPS (`estado`, `logs`, `apagar`, `prender`, `ssh`); `instalar` ya no existe.
- En la PC el backend quedó apagado y deshabilitado, y se cerró el Funnel 8443 del agente del taller (Gonza: no se usa más). Postgres y Redis de la PC siguen para desarrollar.
- **No verificado todavía:** un login con Steam real y una recomendación desde la app contra el VPS (los hace Gonza).
- Pendiente: límite de pedidos por IP y backups de la base fuera del VPS, antes de publicar el video.

## 17 dic 2026: estilo "Incrementales"

- Pedido de Gonza: filtro de estilo **Incrementales** (`Style.INCREMENTAL`: tags "Incremental", "Idler", "Clicker"; sin "Automation", que es Factorio y va en Construcción). En el catálogo local entran 181 juegos (Melvor Idle 2, Leaf Blower Revolution, (the) Gnorp Apologue, Idle Champions...), con la misma regla de tag fuerte que los demás estilos.
- La app ya lo muestra sin versión nueva (pide los estilos al backend). En `desktop` se subió el tope de estilos que se mandan de 19 a 40 (con este son 20): llega con la próxima versión; mientras, elegir los 20 a la vez manda 19.
- Backend: 634 tests pasando. Escritorio: 194. **Desplegado** (a9a2dd4): servicios activos y el JAR tiene el estilo; el endpoint de estilos pide sesión, así que no se lo llamó desde afuera.
- **Dejado para después (pedido de Gonza):** detectar juegos farmeados por cromos (pico de ~73 juegos entre 3 h y 3 h 45 en una cuenta, 48% del perfil). Ojo: algunos de esos sí se juegan de verdad (Bills Must Be Paid).

## 17 dic 2026: QuéJugamos en la Microsoft Store

- **La Store aprobó la presentación 1** (17 dic, mail de Partner Center; clasificación IARC recibida). Ficha: https://apps.microsoft.com/detail/9NH7DQHK4ZSS (Store ID `9NH7DQHK4ZSS`, solo Argentina).
- **Página:** en Windows el botón principal es "Obtener en Microsoft Store"; el `.exe` queda como alternativa ("¿Preferís el instalador?") y el aviso de SmartScreen se explica solo para el `.exe`. Linux sin cambios.
- **Verificado** con Chromium simulando Windows y Linux (servidor local): en Windows el botón de arriba y la tarjeta van a la Store (pestaña nueva), el `.exe` apunta al de la v0.6.0; en Linux, al AppImage. La ficha de la Store responde con el título de la app.
- Gonza probó las recomendaciones nuevas (D-29) desde la app: "bastante mejores", juegos más conocidos y muy buenos (RDR2, etc.).

**Qué NO se verificó**
- Instalar desde la Store en un Windows real.

**Más tarde, 17 dic:** "tres juegos" pasó a "juegos" en la app (entrada y "Para vos"), la página y el texto de la ficha (`docs/microsoft-store.md`). **App v0.6.1 publicada** con ese cambio; el armado falló una vez por un test de grupo lento en CI (pasó al reintentar; se le dio más margen). El paquete `desktop/dist/store/QueJugamos-Store-0.6.1.appx` y la descripción nueva van en una presentación nueva de Partner Center. **Subida por Gonza** (confirmado el 18 dic).

## 17 dic 2026: recomendador con embeddings locales y evaluación offline (D-29)

**Hecho**
- **Evaluación offline** (`OfflineEvaluation`, perfil `eval`): saca de la biblioteca un juego muy jugado y mide en qué lugar queda. Detectó que la popularidad sola le gana a cualquier puntaje de gusto, así que también se mide contra juegos de popularidad parecida. Corre con `cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=eval` y muestra solo números agregados.
- **Embeddings locales:** `bge-small-en-v1.5` con ONNX Runtime en el worker, tokenizador WordPiece propio, tabla `game_embedding` (V16), `EmbeddingJob` cada 10 minutos. Los 4.259 juegos se calcularon en ~100 s. El modelo se baja con `scripts/descargar-modelo.sh`.
- **Puntaje nuevo:** `0,8 × (0,5 tags + 0,5 embeddings) + 0,2 popularidad`; la calidad pasa a ser solo un filtro. Detalle, tabla de resultados y límites en D-29. Sin vectores el motor cae al puntaje de antes.
- Tests: **636 pasando**, incluidos los de la evaluación, el tokenizador, el modelo real (se saltan si no está bajado), el cálculo y la actualización de vectores, y el puntaje (gusto multimodal, popularidad como desempate, el puntaje evaluado es el del motor).

**Resultado de la evaluación** (74 casos, ±3,5 puntos): contra juegos de popularidad parecida, top-10 de 31,1% a 41,9% y percentil de 61,5 a 67,9; contra todo el catálogo, percentil de 68,3 a 84,5.

**Qué NO se verificó**
- **Que a una persona de verdad le gusten más las recomendaciones nuevas.** La evaluación mide parecido con lo que ya jugó. Mirando a ojo las listas de dos personas me parecen más coherentes, pero es una impresión. La prueba real es la métrica D-19 y "¿Les gustó?".
- La muestra son 3 personas y los pesos se eligieron con esos mismos datos (posible sobreajuste).
- No se comparó `all-MiniLM-L6-v2` con la evaluación.
- **Desplegado el 17 dic 2026** (commit 02aee7f): el servicio responde, la migración V16 se aplicó y hay 4.259 vectores. **No se pidió una recomendación real por el servicio público** (necesita sesión): lo verificado es el arranque, la base y los logs sin errores.
- La recomendación de grupo con embeddings tiene tests, pero no se probó con una sala real.

**Pendiente**
1. Mirar los primeros resultados reales desde la app.
2. Probar `all-MiniLM-L6-v2` y otras variantes de texto con la evaluación.
3. Nivel 3: filtrado colaborativo y ajuste de pesos con "¿Les gustó?" cuando haya datos.

## 16 dic 2026: paquete para la Microsoft Store (QuéJugamos 0.6.0)

- **Presentación 1 enviada a certificación** (solo Argentina, gratis, Entretenimiento, con box art y póster de `docs/store/logos/`, notas para los revisores y la justificación de `runFullTrust`). Mientras la revisan, el backend tiene que quedar prendido (corre en la PC de Gonza).

- Cuenta individual creada y nombre **QuéJugamos** reservado en Partner Center. La identidad (`GonzaHidalgo.QuJugamos`, el `CN=` del editor y "Gonza Hidalgo") quedó en las variables del repo `APPX_*`.
- El CI arma el `.appx` con esa identidad; se revisó el manifiesto (identidad, versión 0.6.0.0, Windows 10 1809 a 11 24H2, protocolo `quejugamos://`, 25 imágenes propias con `resources.pri`).
- Política de privacidad publicada: https://gonzxxr.github.io/quejugamos-releases/privacidad.html (contacto quejugamos.off@gmail.com). Guía de la presentación, textos y capturas: `docs/microsoft-store.md` y `docs/store/`.
- El paquete sale de `main`, que respecto del release 0.6.0 de GitHub solo suma apagar el actualizador propio cuando la app viene de la Store.

**Qué NO se verificó**
- Instalar el `.appx` en un Windows real (no hay uno a mano; tampoco se puede instalar sin firmar, lo firma la Store). La certificación de la Store es la primera prueba real.

## 16 dic 2026: página de descarga publicada (D-28)

**Hecho**
- **Página en línea:** https://gonzxxr.github.io/quejugamos-releases/ (`web/`, se publica con `scripts/publicar-web.sh`). Mismo diseño que la app, botón de descarga según el sistema, aviso de Windows explicado, FUSE 2 para Linux, privacidad, preguntas y "gratis siempre".
- **Clips de la app real** grabados con `npm run capture` dentro de un sway sin pantalla: cursor que sigue al mouse real por una curva, clic real (se ve el hover), scroll con rueda, tiempos muertos acortados y fundidos para el bucle.
- **Backend desplegado** (733caa2): el link de invitación lleva a quien no tiene la app a la página.

**Verificación**
- En la URL pública: la página, los estilos, el script, los videos y las fuentes responden 200. Con un navegador simulando Windows, el botón apunta al `.exe` de la v0.6.0 (que responde 200, 115 MB); desde un celular, lleva a la sección de descargas.
- `/unirme/...` en el backend público: el link de descarga apunta a la página.
- Los clips se revisaron cuadro a cuadro: el cursor se mueve de forma continua (antes saltaba porque se movía con una animación CSS que no llegaba entera a la grabación).

**Qué NO se verificó**
- La página en un Windows y un Mac reales, y en Safari (se probó con Chromium simulando cada sistema).

## 16 dic 2026: backend desplegado y app v0.6.0 publicada (invitaciones, D-27)

- **Backend desplegado** (e93ed3e, migraciones V14 y V15). Por la URL pública: salud `UP`; `/me/invites` y `/rooms/{id}/invitables` dan 401 sin token; `/unirme/ABC234?de=1` responde la página con el botón `quejugamos://join/ABC234?de=1`, el link al instalador, `no-store` y la política sin scripts; un código inválido muestra "Este link no sirve".
- **`GetFriendList` contra Steam real, verificado:** con un sync de las 4 cuentas, las 4 tienen la lista pública (21 a 33 amigos cada una) y entre los usuarios hay 5 pares de amigos de Steam: "Invitar" sale con gente real.
- **Visto al verificar:** si se sincronizan varias cuentas a la vez, el cupo de Steam (ráfaga de 5, 1 por segundo) puede saltear los amigos de alguna; se completan en el sync siguiente. Es lo previsto (es un extra), pero queda anotado por si molesta.
- **Publicada la v0.6.0:** https://github.com/Gonzxxr/quejugamos-releases/releases/tag/v0.6.0, con el `.exe`, el AppImage y los `latest*.yml`.

**Qué NO se verificó**
- Que las apps instaladas se actualicen solas a la 0.6.0, y dos personas reales invitándose.
- El protocolo `quejugamos://` abriendo la app desde el navegador en Windows y en Linux (ver la nota del paso 1).

## 16 dic 2026: invitaciones dentro de la app y métricas de invitaciones (D-27, pasos 2 y 3)

**Hecho**
- **Backend:** el worker copia los **amigos de Steam** junto con la biblioteca (V15: `account_friend`, `friends_private`); `GET /rooms/{id}/invitables`, `POST /rooms/{id}/invites`, `GET /me/invites`, `POST /me/invites/{id}/accept|decline` (V15: `room_invite`). Solo se invita a gente conocida, 30 por hora, y no se reinvita a quien rechazó. El reporte de métricas suma `invites`.
- **App:** sección **"Invitar"** en la sala (con por qué se conoce a cada uno y el aviso si la lista de Steam es privada), cartel **"Juan te invitó a su sala"** (consulta cada 10 s) y sección **"Invitaciones"** en Métricas.

**Verificación**
- Backend: **603 tests** (29 nuevos): quién aparece para invitar (sala o recomendación compartida, amigos de Steam en las dos direcciones, sin los que ya están), invitar (desconocidos, uno mismo e ids inexistentes dan lo mismo; solo integrantes; sala vencida; sin duplicados; no reinvitar al que rechazó; límite por hora), recibir, aceptar (anota quién invitó y quién trajo la cuenta; resuelve todas las de la sala; sala vencida o llena), rechazar, la fuente de amigos de Steam con WireMock (lista privada = 401, ids raros afuera, errores reintentables sin filtrar la key), el worker (reemplaza amigos, una lista privada no borra, un fallo no frena la biblioteca) y las métricas. Se rompieron a propósito "solo gente conocida" y "Steam en las dos direcciones" y un test detectó cada una.
- Escritorio: **191 tests** y **19 pruebas de punta a punta** (3 nuevas con Electron real: invitar desde la sala, aceptar el cartel y rechazarlo). Se rompió a propósito "lo que rechacé no vuelve" y el test lo detectó. Capturas revisadas del cartel y de la sala.
- **Defecto encontrado por el e2e, corregido:** con un backend que todavía no manda `invites`, la pantalla de Métricas se rompía entera. Ahora esa sección simplemente no aparece.

**Qué NO se verificó**
- **`GetFriendList` contra Steam real:** está hecho según el comportamiento documentado (lista privada = 401) y probado con WireMock. Se confirma con el primer sync real después de desplegar.
- Dos personas reales invitándose entre sí.

## 16 dic 2026: invitaciones por link (D-27, paso 1)

**Hecho**
- **Backend:** página pública `/unirme/<código>?de=<id>` (sin sesión, sin consultar la base, con política que prohíbe scripts) y `POST /rooms/join` acepta `invitedBy`. Migración **V14**: `room_member.invited_by` y `app_user.referred_by`/`referred_at`. Solo se anota; no hay ningún beneficio.
- **App:** registra `quejugamos://`, toma el link de los argumentos o de una segunda copia y muestra la hoja **"Te invitaron a una sala"** con el aviso de las horas (nunca entra sola). Si llega antes del login, espera. En la sala, botón **"Copiar link"** junto al de copiar el código.

**Verificación**
- Backend: **574 tests** (15 nuevos): se anota quién invitó y quién trajo la cuenta; un invitador que no está en la sala, uno mismo o un id inexistente se ignoran; solo cuenta la primera sala, y solo en cuentas de la última semana; la página no copia nada raro (código o `de` con HTML) y no cambia según exista la sala. Se rompió a propósito la regla "el invitador tiene que estar en la sala" y el test lo detectó.
- Escritorio: **173 tests** y **15 pruebas de punta a punta** (4 nuevas con Electron real: abrir con el link, esperar el login, preguntar y entrar; un link que llega con la app abierta; argumentos que no son invitación; "Copiar link"). Se miró la captura de la hoja y de la sala.

**Qué NO se verificó**
- **El protocolo `quejugamos://` en un sistema real.** Las pruebas le pasan el link a la app como lo haría el sistema, pero no se probó que Windows ni Linux lo abran al tocar un link en el navegador. En Windows se registra al instalar (no hay uno a mano). En Linux, el AppImage solo lo registra si el escritorio lo integra (por ejemplo con AppImageLauncher); sin eso, el botón de la página no abre la app y queda escribir el código.
- Tocar el link desde WhatsApp (los esquemas propios no son links tocables ahí; por eso el link compartido es `https://`).

**Pendiente**
- Publicar la versión con esto (la app instalada no tiene ni el botón ni la hoja).

## 16 dic 2026: app v0.5.0 publicada

- **Publicada la v0.5.0** con "¿Les gustó?" (D-26): https://github.com/Gonzxxr/quejugamos-releases/releases/tag/v0.5.0. Con `scripts/publicar-version.sh`: tag `desktop-v0.5.0`, GitHub Actions (tipos, tests e instaladores) y release con el `.exe` de Windows, el AppImage de Linux y los `latest*.yml` de la autoactualización.
- El backend con los endpoints de feedback ya estaba desplegado desde el día anterior, así que la app nueva encuentra todo del otro lado.
- El script exige que `main` ya esté en origin antes de publicar: hay que hacer `git push` primero.

**Qué NO se verificó**
- Que una app ya instalada (v0.4.0) se actualice sola y muestre la tarjeta. Falta mirarlo en la PC de Gonza o en la del amigo.

## 15 dic 2026: "¿Les gustó?" (D-26)

**Hecho**
- **Backend:** `game_feedback` (V13), `GET /api/v1/me/feedback/pending` (204 si no hay), `POST /api/v1/me/feedback`, `POST /api/v1/me/feedback/snooze`. Reusa los casos de la métrica. El empuje colaborativo ignora los "No era para mí". El reporte de métricas suma `feedback`.
- **App:** tarjeta arriba de "Vos" ("¿Te gustó Hades?" o "No llegaste a jugar Hades. ¿Qué pasó?", con "Prefiero no responder"), "¡Gracias!" con resorte y la sección "¿Les gustó?" en Métricas.

**Verificación**
- Backend: **559 tests** (11 nuevos de punta a punta con Postgres real: cuándo pregunta y cuándo no, respuesta que no corresponde, "Prefiero no responder", "Ahora no" dos veces, casos ajenos, orden, casos viejos, empuje colaborativo, reporte). Se rompió a propósito el filtro de "No era para mí" y el test lo detectó.
- Escritorio: **149 tests** y **11 pruebas de punta a punta** (2 nuevas: responder con el mouse y no responder con el teclado). Capturas revisadas de la pregunta, el agradecimiento y Métricas.
- **Defectos que encontraron los tests, ya corregidos:** (1) el foco se perdía al agradecer (el "¡Gracias!" se monta después de que se va la pregunta y se intentaba enfocar antes); (2) Chromium leía "¿Te gustó Hades ?" con un espacio de más, porque el resaltado es `inline-block` (jsdom no lo reproduce: lo vio la prueba con Electron).
- Al pasar, se arreglaron dos pruebas viejas frágiles que tomaban "la primera tabla" de Métricas.

**Qué NO se verificó**
- Con datos reales: todavía no hay casos cerrados (los primeros se cierran cuando pasen 2 horas jugadas o 14 días desde que se eligió).
- Las pruebas e2e fallaron una vez todas juntas con "electron.launch: Target page, context or browser has been closed" a los 230 ms, y en la corrida siguiente arrancaron bien sin cambiar nada. Ya había pasado ayer; la causa no está clara.

## 15 dic 2026: el backend queda prendido (D-25)

**Hecho**
- QuéJugamos corre como **servicio de systemd** (API y worker) en el **puerto 8085**, abierto siempre por Funnel en el 10000. Arranca con la PC sin iniciar sesión y se relanza solo si se cae.
- `scripts/desplegar.sh` (subir cambios, con vuelta atrás) y `scripts/servidor.sh` (`estado`, `logs`, `apagar`, `prender`, `instalar`). Se borró `probar-con-amigos.sh`.

**Verificación**
- Por la URL pública: salud `UP`, `/api/v1/me` sin token da 401 y el login de Steam usa `realm` público.
- Matando el proceso con `kill -9`, systemd lo relanzó y respondió a los 13 s.
- Desplegando un JAR roto, detectó la caída y volvió al anterior en 15 s (la primera versión tardaba 2 minutos: con `Restart=on-failure` el servicio nunca figura "failed"; ahora mira el contador de reinicios). Un despliegue normal tarda unos 20 s.
- El Funnel del webhook del taller (8443 → 8080) sigue igual.

**Qué NO se verificó**
- Un reinicio real de la PC: el arranque sin sesión quedó activado (`Linger=yes`) y los servicios habilitados, pero no se reinició para verlo.

## 15 dic 2026: primera prueba real con un amigo

- Con `./scripts/probar-con-amigos.sh` (Funnel en el 10000, backend con el arreglo de "Estrategia"), un amigo instaló la v0.4.0, inició sesión con Steam y probó la app con Gonza: según Gonza, **todo funcionó**. Antes de abrirlo se comprobó por la URL pública: salud `UP`, 401 sin token y login de Steam con `realm` y `return_to` públicos.
- Queda sin detalle (lo contó Gonza, no se miraron logs): sistema operativo del amigo, si la placa se detectó bien y si la autoactualización corrió en su máquina.

## 15 dic 2026: "Estrategia" sin ruido (D-22)

**Hecho**
- El estilo **Estrategia** ahora pide, además del tag fuerte, el **género "Strategy" de Steam**. Los demás estilos no cambian.

**Verificación**
- Backend: **548 tests** (dos nuevos: el estilo con y sin género, y el filtro de punta a punta en el motor).
- Contra el catálogo real (consulta directa a Postgres): de 619 juegos que entraban, quedan 569. Salen Persona 5 Royal, Metaphor: ReFantazio, Shin Megami Tensei III, Buckshot Roulette, Ultimate Custom Night, World of Tanks, Totally Accurate Battlegrounds, buscaminas e incrementales.

**Qué NO se verificó**
- La app con el backend nuevo: el backend local corriendo es el de antes; el cambio se ve al reiniciarlo.

## 15 dic 2026: cambio al diseño "Club" (dirección B, D-24)

**Hecho**
- Toda la app pasó de Cartelera (A) a **Club (B)**, porque los amigos que la probaron dijeron que pega más y Gonza coincidió: negro azulado, lima eléctrico, Bricolage Grotesque + Geist, pastillas y esquinas amplias, riel lateral (Vos · Grupo · Juegos · PC), título con la palabra resaltada.
- Pantallas: Vos (grilla 1,35/1/1 con el ranking sobre la portada), Grupo (entrada y sala), Juegos, PC, Métricas, la ficha, el login, la página de vuelta de Steam y el ícono (el "¿?" lima). `tools/icon/` lo regenera.

**Verificación**
- Escritorio: **132 tests** y **9 pruebas de punta a punta**. Todas las pantallas revisadas en capturas con recomendaciones reales (se corrigieron fichas del login corridas y la etiqueta "Hasta" pisada).

**Qué NO se verificó**
- Windows: tipografías y esquinas se ven igual por ir empaquetadas, pero falta mirarlo en una PC con Windows.
- El validador de paleta de la guía de visualización no estaba disponible en esta sesión: para el gráfico se reutilizó el par ya validado y solo se recalculó a mano el contraste sobre la superficie nueva.

## 15 dic 2026: biblioteca en las recomendaciones y arreglo de la ficha (D-23)

**Hecho**
- **Arreglo:** la ficha de un juego se quedaba a medio abrir (portada y nada más) y había que reiniciar. La entrada y salida pasaron de una animación compartida en JS a CSS, que termina siempre, con un plazo de respaldo al cerrar. La ficha nunca es más alta que la ventana.
- **"Lo tenemos todos" / "Alguno lo tiene"** (solo: "Ya los tengo"): recomendar de las bibliotecas en vez de juegos nuevos (D-23).
- **La métrica cuenta desde que se elige** (V12): sin esto, elegir un juego ya jugado contaba como éxito al instante.

**Verificación**
- Backend: **549 tests** (motor con tres tipos de biblioteca, endpoint de punta a punta, métrica con horas previas). Escritorio: **132 tests**.

**Qué NO se verificó**
- El bug de la ficha: no se pudo reproducir el cuadro exacto con el backend falso (la ficha abre bien también con la ventana escondida); el arreglo elimina la causa probable (animación compartida que depende de cuadros). Pendiente confirmar con Gonza en uso real.

## 14 dic 2026: rediseño "Cartelera" y filtro por estilo (v0.3.0)

**Hecho**
- **Arreglo:** "Ver más" ya no muestra por un segundo "no hay juegos" antes de cargar.
- **Filtro por estilo (D-22):** 19 estilos (Roguelike, Granja, Terror, Soulslike, Para juntadas...) como etiquetas en "Para esta noche" y en la sala; varios = cualquiera. Se decide con los votos crudos de la comunidad.
- **Rediseño completo (D-21):** todas las pantallas (login como afiche, Para esta noche con destacada + dos + lista, Con amigos, Tu biblioteca, Tu PC, Métricas, la ficha), ícono nuevo, sin vidrio ni desenfoques ni chispitas. Los resortes quedan.

**Verificación**
- Backend: **541 tests**. Escritorio: **128 tests** y **9 pruebas de punta a punta** (la lista cerrada de funciones de la ventana suma `styles`, que solo lee una lista pública).
- Estilos contra el catálogo real: Granja 27 juegos (Forager...), Roguelike 48 (Roboquest, Risk of Rain...), Carreras 41, Para juntadas 11 (Among Us, Stumble Guys...).
- Todas las pantallas revisadas en capturas con recomendaciones reales: se corrigieron el número pegado a la portada, la coma colgando en la barra compacta, las portadas de reemplazo con degradé azul-violeta y la chispita de "Recomendar de nuevo".

**Qué NO se verificó**
- El rediseño en Windows (tipografías y textura de papel): debería verse igual porque todo va empaquetado, pero falta mirarlo en la PC del amigo.
- "Estrategia" todavía trae algo de ruido; ajustar con uso.

## 14 dic 2026: empuje colaborativo (adelanto del nivel 3)

**Hecho (D-20)**
- Lo que les encantó (más de 2 horas en 14 días, D-19) a **3 o más personas con gustos parecidos** sube un poco en las recomendaciones, con tope, y se explica sin nombres: "A 3 jugadores con gustos parecidos a los tuyos les encantó".
- Parámetros configurables en `application.yml`. No cambió la app: el motivo llega como texto.

**Verificación**
- Backend: **535 tests**. Motor: con 3 personas parecidas sube y lo dice; con 2 no; gente con gustos distintos no cuenta; el tope impide que un juego que no es para vos salte; en grupo habla a "ustedes"; los integrantes no son evidencia de sí mismos; el mínimo se puede cambiar. De punta a punta: con 3 personas que lo jugaron 2,5 horas aparece el motivo; si lo abrieron sin jugar, no.
- Con los datos reales de Gonza: las recomendaciones siguen respondiendo (unos 0,9 s por pedido de 15 juegos); todavía no hay éxitos, así que no empuja nada.

## 14 dic 2026: la métrica principal (Mes 1, hito 11)

**Hecho (D-19)**
- **"Ver en Steam"** en el detalle de "Para vos" y de la sala: abre el juego en Steam y cuenta como elegido. "¡Jugamos este!" también abre Steam.
- **Backend:** `game_acceptance` (V11), cálculo de la métrica (por persona, 14 días, más de 2 horas), seguimiento diario de bibliotecas, `GET /admin/metrics` solo para `ADMIN_STEAM_IDS`.
- **Pantalla "Métricas"** (solo administradores): el porcentaje grande, llegaron / no llegaron / pendientes, abiertos contra elegidos en grupo, grupos, casos cerrados por semana (gráfico con tabla) y los últimos juegos con su estado.

**Verificación**
- Backend: **526 tests** (cálculo con casos hechos a mano, historiales de horas en Postgres real: llegó al tercer día, llegó el día 17 y no cuenta, nunca lo compró, grupo de 3 donde llegan 2; seguimiento diario; 404 para quien no es administrador). Escritorio: **125 tests** y **9 pruebas de punta a punta**.
- Con el backend real: Gonza figura como administrador, el juego trae su número de Steam (CS: Source = 240), abrirlo aparece como pendiente en la métrica (prueba borrada después).
- El gráfico se revisó en pantalla: en la primera versión las barras no coincidían con el eje y las fechas se pisaban; corregido.

## 14 dic 2026: CI y autoactualización (Mes 1, hito 10)

**Hecho**
- **CI** (`.github/workflows/ci.yml`): en cada push a `main` y en cada pull request corren los tests del backend (Testcontainers) y de la app (tipos, unitarios y pruebas de punta a punta con Electron sin pantalla). Un minuto por parte.
- **Autoactualización (D-18):** la app instalada busca versiones nuevas en el repo público `Gonzxxr/quejugamos-releases`, las baja sola y avisa "Hay una versión nueva · Reiniciar". La barra lateral muestra la versión.
- **`./scripts/publicar-version.sh`** publica una versión con un comando.
- **Primera versión pública: v0.1.1** (https://github.com/Gonzxxr/quejugamos-releases/releases/tag/v0.1.1).

**Verificación**
- Escritorio: **115 tests** y **7 pruebas de punta a punta**; CI en verde.
- **Actualización real:** una 0.1.0 empaquetada se actualizó sola a la 0.1.1 publicada (aviso, reinicio, archivo reemplazado con el mismo sha512 que el publicado, se volvió a abrir).
- Se encontró que los AppImage no abren sin FUSE 2 en CachyOS; la guía ahora lo explica.

**Qué NO se verificó**
- La actualización en Windows (NSIS): se arma y se publica igual que la de Linux, pero falta verla en un Windows real.

## 14 dic 2026: filtro de hardware (Mes 1, hito 9)

**Hecho (D-17)**
- **Tabla curada** de placas en 12 niveles y **reglas** para procesadores; traductor de requisitos y de lo que informa la PC. Verificada con requisitos reales y con Blender Open Data (CC0).
- **Backend:** nivel mínimo de cada juego (V10, recalculado si cambia la tabla), "Mi PC" (`GET/PUT/DELETE /me/hardware`, `GET /hardware/gpus`), veredicto por jugador en cada recomendación, motivos ("Corre en tu PC (pide GTX 960 y tenés RTX 3060)", "La PC de Juan no llega") y `runsOnly`.
- **App:** invitación en "Para vos", **hoja de permiso** con lo que se manda, pantalla **Mi PC** (corregir la placa a mano, borrar), **insignias** verde/naranja/rojo e interruptor **"Solo lo que corre"** (en la sala, "en todas las PCs").

**Verificación**
- Backend: **512 tests**. Escritorio: **107 tests** y **7 pruebas de punta a punta** (una nueva: permiso, aviso, interruptor y borrar).
- Cobertura real: GPU 2.349 de 2.598 requisitos (90%), CPU 94%. Blender: Spearman 0,84 (NVIDIA/CUDA) y 0,96 (AMD/HIP).
- En la PC de Gonza, WebGL detecta "AMD Radeon RX 6600" (nivel 9) y el Ryzen 5 5500 (nivel 8).
- **Defectos que encontraron los datos reales, ya corregidos:** "Core i3-380UM" daba nivel 0 y cortaba todo el recálculo (ahora los niveles se acotan y un juego raro no frena al resto); "DirectX 8.1" no se estimaba; la RAM informada (15,5 GB de 16) habría marcado "justo" juegos que piden 16 GB.

**Qué NO se verificó**
- La detección por WebGL en Windows real y en una notebook con dos placas (va a ser parte de la prueba con el amigo).

## 14 dic 2026: listo para probar con un amigo (Mes 1, hito 8)

**Hecho**
- **Instaladores:** `QueJugamos-Setup-0.1.0.exe` (Windows, NSIS) y `QueJugamos-0.1.0.AppImage` (Linux), con ícono propio y la URL pública fija adentro. GitHub Actions (`.github/workflows/desktop-installers.yml`) corre tipos y tests y después arma los dos. Decisiones en D-16.
- **Backend por internet con Tailscale Funnel** en el puerto 10000; `PUBLIC_BASE_URL` apunta ahí.
- **`scripts/probar-con-amigos.sh`:** levanta Postgres, Redis, web y worker, abre Funnel y lo cierra todo con Ctrl+C. Revisa que el 8080 esté libre (lo comparte con el agente del taller).
- **Guía para el amigo:** `docs/probar-con-un-amigo.md`.

**Verificación**
- El run de Actions terminó bien: tipos, 92 tests, instalador de Windows y AppImage.
- El AppImage local se extrajo y se abrió: muestra el login con la URL pública fija.
- Con Funnel abierto, por el camino público real (DNS externo → relay de Funnel): `/actuator/health` responde `UP`, `/api/v1/me` sin token da 401 y el login redirige a Steam con `realm` y `return_to` públicos. Después se cerró el puerto 10000.

**Qué NO se verificó**
- El instalador de Windows no se abrió en un Windows real (no hay uno a mano ni Wine). Lo va a probar el amigo.
- Un login real completo por Funnel (necesita una persona en Steam).

## 14 dic 2026: modo grupo en la app (Mes 1, hito 7)

**Hecho**
- **Backend:** `GET /me/rooms`, avatar de cada integrante, última recomendación en la vista de la sala, resultado completo guardado y compartido (`V9__shared_room_results.sql`), y "¡Jugamos este!" con quién eligió. Decisiones en D-15.
- **App, pantalla "Grupo":**
  - Entrada con "Crear una sala" y "Unirme con un código" (seis casillas que saltan solas y aceptan pegar), y el aviso de privacidad de D-11.
  - Sala con el código para invitar (botón "Copiar"), los integrantes que aparecen en vivo y cuánto falta para que venza.
  - Filtros, "Recomendar para el grupo", resultado **"Para ustedes"** con cuánto encaja cada juego con cada uno, "¡Jugamos este!" y el aviso "Van a jugar X · lo eligió Y" para todos.
  - Salir con confirmación; si la sala vence, vuelve a la entrada con un aviso.
- Las tarjetas, la lista, el detalle y los filtros ahora son componentes compartidos entre "Para vos" y la sala.

**Verificación**
- Backend: **414 tests**. Escritorio: **92 tests** y **6 pruebas de punta a punta**. Hay tres de grupo con un backend falso donde un amigo entra solo y elige desde "su" app.
- Los tests encontraron dos defectos, ya corregidos: (1) en las casillas del código se perdían caracteres al tipear rápido (la casilla siguiente leía el valor viejo y devolvía el foco a la primera); (2) con la barra compacta visible, el botón de la acción quedaba duplicado para el teclado y el lector de pantalla (ahora la copia oculta es `inert`).

**Qué NO se verificó todavía**
- Con un amigo real: hace falta el backend accesible por internet y el instalador (siguiente hito: Tailscale Funnel e instaladores para Windows y Linux).

## 14 dic 2026: tags que son gusto, juegos solo VR afuera y más recomendaciones en grupo

**Hecho**
- **Tags (D-14):** se descartan los que no son gusto (Singleplayer, Multiplayer, Co-op, Free to Play, VR...) y el resto pesa según qué tan raro es en el catálogo.
- **Solo VR:** categoría "VR Only" de Steam guardada en `game_mode.vr_only` (`V8__vr_only.sql`); esos juegos no se recomiendan.
- **Grupo:** `POST /api/v1/rooms/{id}/recommendations` acepta `limit` en el cuerpo (3 a 48), como el modo solo. La pantalla de grupo de la app todavía no existe; cuando se haga, reusa la lista "Más para vos".

**Verificación**
- Backend: **407 tests**. Fixture real nuevo: la ficha de Propagation VR (categoría "VR Only").
- Con los datos reales de Gonza: ver D-14 (motivos nuevos y el efecto secundario de "Vampires").
- **Solo VR con datos reales:** el worker releyó las 112 fichas con tag VR; **37 son "VR Only"** (Half-Life: Alyx, Beat Saber, Gorilla Tag, Propagation VR...) y las otras 75 (como Subnautica) siguen siendo candidatas. En las 48 recomendaciones, normales y solo gratis, ya no aparece ningún juego VR.

## 14 dic 2026: encabezado al estilo Apple y "Más para vos"

**Pedido de Gonza:** el título "Para vos" quedaba flotando sin fondo sobre las tarjetas al hacer scroll, y quería más recomendaciones que las tres.

**Hecho**
- **Encabezado como en las apps de Apple** (`PageHeader`): el título grande se va con el scroll y aparece una barra translúcida con el título chico y las acciones (en la biblioteca, "Sincronizar"). Usa `IntersectionObserver`; respeta los botones de ventana de Windows y Linux.
- **"Más para vos":** debajo de las 3 principales, una lista de 12 más (portada, mejor motivo, precio). "Ver más" suma de a 15 hasta 48; si el backend devuelve menos de lo pedido, avisa que no hay más. Al cambiar un filtro vuelve a la primera tanda. Las filas se abren con la misma transición que las tarjetas.
- **Backend:** `GET /api/v1/me/recommendations?limit=` (3 a 48, por defecto 3). Las salas siguen con 3. Cada juego mostrado queda registrado con su posición.

**Verificación**
- Backend 393 tests; escritorio 68 tests y 3 de punta a punta.
- Con las 48 recomendaciones reales de Gonza: la lista se ve bien, y se nota más el problema de los tags genéricos: muchas filas dicen "Tiene lo que más jugás: Multiplayer, Shooter, Action".

## 14 dic 2026: app de escritorio (Mes 1, hito 6)

**Hecho**
- **`desktop/`**: Electron + React + TypeScript con electron-vite. Pantallas: login, "Para vos" (recomendaciones) y biblioteca. Decisiones en D-13.
- **Login con Steam por loopback** en `127.0.0.1`, con `state` al azar, timeout de 5 minutos y cancelación. El navegador muestra "Listo, ya entraste" al volver.
- **Sesión segura:** la ventana nunca ve tokens; el de refresco va cifrado con el llavero del sistema (en la máquina de Gonza, gnome-keyring vía libsecret).
- **"Para vos":** tres tarjetas con portada, precio en pesos y dólares, y motivos. Filtros de modo, solo gratis y presupuesto. Al abrir una tarjeta se ve el detalle con todos los motivos y los tags.
- **Biblioteca:** jugado hace poco, grilla de portadas y botón de sincronizar con sus estados ("Sincronizando…", "Disponible en 4 h"). Si el perfil es privado, explica cómo hacerlo público.
- **Backend:** nombre y avatar de Steam (`GetPlayerSummaries`) en cada sync; `/me` devuelve `avatarUrl` y `/me/library` devuelve `coverUrl`. Migración `V7__user_avatar.sql`.

**Verificación**
- Backend: `./mvnw clean verify`, **391 tests**.
- Escritorio: `npm test`, **63 tests** (Vitest: login, loopback, sesión con renovación concurrente, guardado del token, pantallas con Testing Library). `npm run e2e`, **3 pruebas de punta a punta** con Playwright contra un backend falso: el recorrido completo, que la ventana no tiene Node ni tokens y que no puede navegar ni abrir ventanas.
- Un test de concurrencia se verificó rompiendo a propósito la renovación única: falla como debe.
- **Con datos reales:** el sync trajo el nombre (Gonzxxr) y el avatar de Steam. Las pantallas se revisaron con respuestas reales del backend local (capturas fuera del repo).

**Qué NO se verificó todavía**
- **Un login real completo desde la app**, porque necesita que Gonza inicie sesión en Steam en el navegador. Cómo probarlo: backend web corriendo, `cd desktop && npm run dev`, botón "Entrar con Steam".
- El instalador (electron-builder) y la app en Windows o macOS.

**Qué se vio y queda por mejorar**
- **Juegos solo de realidad virtual** (Propagation VR) aparecen en "solo gratis": el recomendador tiene que excluirlos.
- Los tags genéricos ("Multiplayer", "Action") siguen apareciendo en "Tiene lo que más jugás".
- El paquete de la interfaz pesa unos 930 KB; para una app de escritorio no importa todavía.

**Pendiente**
1. Login real desde la app (Gonza).
2. Excluir juegos solo VR y bajarles el peso a los tags genéricos.
3. Modo grupo en la app (salas con código) y probarlo con un amigo real.
4. Base de benchmarks de hardware.

## 14 dic 2026: descubrimiento, precios verificados y prueba con datos reales (Mes 1, hito 5)

**Hecho (commit 7441ce4, la nota no se había escrito)**
- **Catálogo para descubrir:** juegos populares desde SteamSpy (no oficial) y tags de la comunidad con votos (`CATALOG_SEED`, `GAME_TAGS` en la cola). Migración `V5__discovery_and_prices.sql`.
- **Precios:** USD por región (`cc=ar`) con refresco en lote, historial de precios, cotización oficial desde dolarapi.com e impuestos en `tax_rule`.
- **Recomendador de descubrimiento** (D-12): solo juegos nuevos (menos de 2 h para todos), afinidad por tags y géneros, calidad (Wilson), filtros de presupuesto en pesos, solo gratis y modo. `GET /api/v1/me/recommendations?mode=&freeOnly=&maxPriceArs=`.

**Arreglos de hoy**
- **Impuestos (D-04):** Gonza verificó que US$ 10 se pagan $ 20.026 con cualquier tarjeta, o sea oficial × 1,21. V5 había cargado Ganancias 30% + IVA 21% + IIBB 2% (× 1,53, un 26% de más). `V6__only_iva_on_steam.sql` deja solo el IVA. Hay un test con ese caso real.
- **Juegos sin tags ganaban:** se medían solo por géneros y sacaban afinidad 1 con "Action". Con los datos reales, el top 3 eran Counter-Strike, Morrowind y Dark Souls II, ninguno con tags cargados. Se reprodujo con un test y ahora, si el perfil tiene tags, todos los juegos se miden en la misma escala.

**Verificación**
- `./mvnw clean verify`: todo en verde (381 tests).
- **Con la cuenta real de Gonza**, el top 3 pasó a ser Counter-Strike: Source ("Parecido a Counter-Strike 2 (655 horas)"), Saints Row: The Third y Risk of Rain Returns, con precios en pesos que coinciden con la fórmula verificada (US$ 5,69 → $ 11.395).
- Base local: 2.207 juegos, unos 1.970 con ficha y 1.500 con tags; el resto se completa con el worker corriendo (límites de pedidos de Steam y SteamSpy).

**Qué se vio y queda por mejorar**
- Tags genéricos ("Multiplayer", "Action") aparecen en "Tiene lo que más jugás" y pesan en la afinidad; conviene ignorarlos o bajarles el peso.
- Counter-Strike: Source es casi el mismo juego que CS2; tal vez no debería contar como "descubrir" (misma franquicia).
- FC 27, Arena Breakout y MARVEL SNAP no tenían tags al momento de la prueba, así que el perfil de Gonza todavía no los refleja del todo.

**Pendiente**
1. Cliente de escritorio (Electron + React): plan primero.
2. Probar el modo grupo con un amigo real.
3. Base de benchmarks de hardware.

## 14 dic 2026: revisión, arreglos y recomendador nivel 1 (Mes 1, hito 4)

**Revisión del código hecho hasta ahora (arreglos)**
- **Sync concurrente:** dos usuarios que sincronizaban a la vez un juego nuevo hacían fallar el sync de uno (`DuplicateKeyException`). Se reprodujo con un test que fuerza el peor orden y se corrigió con `ON CONFLICT` y reuso del juego del otro.
- **Juegos que salen de la biblioteca** (reembolsos) quedaban para siempre. Ahora el sync los borra, solo con perfil público. El historial de horas se conserva.
- **`sync_job` crecía sin límite.** Job de mantenimiento en el worker (cada 6 h): borra trabajos `DONE` de más de 7 días y `FAILED` de más de 30, crea las particiones de `playtime_snapshot` con 3 meses de anticipación (y mueve filas que hayan caído en la DEFAULT) y refresca `game_popularity`.
- Menores: un trabajo cuya cuenta o juego ya no existe falla sin reintentar; el enfriamiento del sync tiene su propia propiedad (`quejugamos.library.sync-cooldown`); `MeController` usa el `Clock`.

**Recomendador nivel 1**
- `GET /api/v1/me/recommendations?freeOnly=` (solo) y salas: `POST /api/v1/rooms`, `POST /api/v1/rooms/join`, `GET /api/v1/rooms/{id}`, `POST /api/v1/rooms/{id}/leave`, `POST /api/v1/rooms/{id}/recommendations`.
- Fórmulas y motivos en `decisiones.md` D-10 y D-11. Cada recomendación queda registrada (`recommendation`, `recommendation_member`, `recommendation_item`). Migración `V4__rooms_and_recommendations.sql`.
- Vista materializada `game_popularity` para no recorrer toda `library_entry` en cada pedido.

**Verificación**
- `./mvnw clean verify`: **332 tests pasando**.
- **Con los datos reales de Gonza**, el modo solo devuelve CS2 (655 h), ROB RUN (197 h, jugado hace poco) y EA FC 27 (173 h), con razones correctas; solo gratis: CS2, ROB RUN y MARVEL SNAP. Wallpaper Engine, la demo y el Playtest no aparecen.
- Un test de diversidad mostró que con la penalización inicial (0,35) salían tres shooters seguidos; se subió a 0,6.
- **El modo grupo no se probó con usuarios reales** (no hay un segundo usuario todavía). Está cubierto por tests de integración con varios usuarios.

**Pendiente**
1. **Decidir qué es "recomendar" en modo solo** (D-12): hoy devuelve lo que más juega; para descubrir hace falta catálogo más amplio y una variante "algo nuevo".
2. Probar el modo grupo con un amigo real.
3. Cliente de escritorio (Electron + React).
4. Fuente de tags de la comunidad y base de benchmarks de hardware.
5. Módulo de precios (USD + ARS con impuestos) para el filtro de presupuesto.

## 13 dic 2026: catálogo de juegos (Mes 1, hito 3)

**Hecho**
- **Fichas desde la tienda de Steam** (`appdetails`): tipo (GAME, DLC, DEMO...), gratis o no, fecha de lanzamiento, géneros, modos (single, multi, coop, PvP, con su variante online y local), requisitos de PC (RAM y disco en MB, más el texto), portada, Metacritic y descripciones **en texto plano**. Migración `V3__catalog_enrichment.sql`.
- **Tipo de trabajo `CATALOG_ENRICH`** en la misma cola, con su propio rate limiter (`steamstore`, 30 por minuto).
- **Cuándo se encola:** al sincronizar una biblioteca, los juegos sin ficha entran con prioridad 3; además un barrido cada 10 minutos (`CatalogSweeper`) encola lo pendiente o vencido, empezando por los juegos que más usuarios tienen.
- **Refresco:** fichas a los 30 días; juegos que Steam no tenía, a los 7. Un juego sin ficha queda `UNAVAILABLE` y no se reintenta en cada sync.
- Los fixtures de los tests son **respuestas reales** de Steam (Counter-Strike 2, Vampire Survivors, ROB RUN y un id inexistente).

**Verificación**
- `./mvnw clean verify`: **251 tests pasando**.
- **Contra la tienda real de Steam:** los 14 juegos de la biblioteca de Gonza quedaron enriquecidos (14 de 14, 0 errores, unos 55 segundos con el límite configurado).
- Los tests encontraron dos defectos reales en mi código, ya corregidos: varios `<br>` seguidos colapsaban en un solo salto (se perdían los cortes de párrafo), y una ficha con solo el título "Minimum:" generaba un registro de requisitos vacío.

**Qué se vio en los datos reales y queda por resolver**
- **Hay cosas que Steam llama GAME y no son juegos:** Wallpaper Engine (géneros "Animation & Modeling", "Design & Illustration") y un Playtest (Permafrost Playtest, sin géneros ni modos). Una demo sí se distingue (`kind = DEMO`). El recomendador no puede asumir que `kind = GAME` alcanza; hay que excluir por género y por falta de modos.
- **Deadlock** (no lanzado, solo con invitación) llegó con requisitos "TBD" y sin fecha. Los datos faltantes son normales; el recomendador tiene que tolerarlos.
- **Faltan los tags de la comunidad** (Roguelike, Souls-like...), que Steam no entrega en esta API. Es lo que más ayudaría a comparar juegos; requiere otra fuente.
- **`max_players` queda siempre vacío**: Steam no lo informa.
- Los **puntajes de CPU y GPU** para comparar hardware no existen todavía: los requisitos son texto ("GTX 960 or Radeon RX 5500"). Cruzarlos con el hardware de cada jugador necesita una base de benchmarks.

**Pendiente inmediato**
1. Job de mantenimiento de particiones de `playtime_snapshot` (rango actual hasta jun 2027).
2. Cliente de escritorio (Electron + React): login con el loopback `127.0.0.1` y biblioteca.
3. Primer recomendador (nivel 1): filtros por modo y hardware, y puntaje por horas jugadas. Ya hay datos reales para probarlo.
4. Decidir la fuente de tags de la comunidad.
5. Traer el nombre y avatar de Steam.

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
