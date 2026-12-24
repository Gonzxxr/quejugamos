<p align="center"><img src="web/icon.png" width="84" alt=""></p>
<h1 align="center">QuéJugamos</h1>
<p align="center">Mira el Steam de todo el grupo y recomienda qué jugar, con el porqué de cada juego.</p>
<p align="center">
  <a href="https://apps.microsoft.com/detail/9NH7DQHK4ZSS">Microsoft Store</a> ·
  <a href="https://gonzxxr.github.io/quejugamos-releases/">Página del proyecto</a> ·
  <a href="README.en.md">English</a>
</p>

![Recomendaciones para un grupo, con el motivo de cada juego y el precio en pesos](docs/store/capturas/1-para-ustedes.png)

Un grupo de amigos nunca sabe qué jugar: uno no tiene el juego, a otro no le corre y a un tercero no le gusta. QuéJugamos cruza las bibliotecas, las horas jugadas, la PC y el presupuesto de todos, y propone juegos que le sirvan al grupo entero.

Es una app de escritorio gratis, publicada en la Microsoft Store, con el backend en producción.

| Sala con amigos | Para una persona |
|---|---|
| ![Sala con código de invitación y filtros](docs/store/capturas/2-sala.png) | ![Recomendaciones individuales](docs/store/capturas/3-para-vos.png) |

*Las capturas usan datos de ejemplo.*

## Cómo funciona

```mermaid
flowchart LR
    app["App de escritorio<br/>Electron + React"] -->|HTTPS| web["API<br/>Spring Boot, perfil web"]
    web --> pg[("PostgreSQL<br/>datos y cola de trabajos")]
    web --> redis[("Redis<br/>límites y códigos de un solo uso")]
    worker["Worker<br/>mismo JAR, perfil worker"] --> pg
    worker --> redis
    worker -->|con límite de pedidos| ext["Steam, SteamSpy,<br/>cotización del dólar"]
```

La regla que ordena todo: **la API nunca espera a un tercero para recomendar**. Steam limita los pedidos y a veces se cae, así que un worker trae los datos en segundo plano y las recomendaciones se calculan solo con lo que ya está guardado.

- **Backend:** Java 21, Spring Boot 3, Spring Security, PostgreSQL 16 con Flyway, Redis.
- **Cliente:** Electron, React y TypeScript.
- **Recomendador:** tags de la comunidad más embeddings de un modelo local (`bge-small-en-v1.5` con ONNX Runtime), sin APIs de IA pagas.
- **Infraestructura:** VPS Linux con systemd y Docker, GitHub Actions para CI y despliegue.

## Problemas interesantes

**La recomendación tardaba medio segundo.** Medí cada etapa antes de tocar nada. Primero pasé el catálogo a memoria. Después encontré que lo más caro era escribir los motivos ("Parecido a X") para unos 2.900 candidatos cuando se muestran 15. Al calcularlos solo para los elegidos y guardar el gusto de cada persona, el caso más pesado bajó **de 473 a 97 ms**, con resultados idénticos a los de antes. En el servidor, la API pasó de unas 2 a unas 17 recomendaciones por segundo. ([D-37 a D-39](docs/decisiones.md))

**La cola atendía en el orden equivocado.** Steam entrega la ficha de un juego cada 2 segundos. En una simulación de 600 altas en 4 minutos, solo **32 de 600** personas tenían casi toda su biblioteca lista a los 90 minutos. Ahora sale primero el juego que comparte más gente: **586 de 600**, con el mismo límite de pedidos. ([D-43](docs/decisiones.md))

**La cola de trabajos es una tabla de PostgreSQL.** Con `FOR UPDATE SKIP LOCKED`, varios workers toman trabajos sin pisarse; si uno muere, otro retoma lo que dejó. Para este volumen, Kafka era una pieza más para mantener sin nada a cambio.

**¿Cómo saber si recomienda mejor?** Una evaluación esconde un juego que la persona ya jugó 10 horas o más y mira en qué puesto lo recomienda el motor. Con ella elegí la mezcla de tags, embeddings y popularidad: el juego escondido pasó del percentil 68 al 84. La muestra es chica (74 casos de 3 personas), así que es una señal y no una prueba. ([D-29](docs/decisiones.md))

**Una falla que nadie vio.** Un proveedor empezó a contestar errores con estado 200, y la carga nocturna falló en silencio. Además de corregirlo, agregué avisos al celular y una señal de vida externa, que también detecta la caída del servidor entero. ([D-44](docs/decisiones.md)) Las tendencias (tiempos, cola, APIs externas) se ven en un tablero de Prometheus y Grafana. ([D-45](docs/decisiones.md))

## Seguridad

- Login con Steam por OpenID: la app nunca ve la contraseña.
- Los tokens de refresco rotan en cada uso, y reutilizar uno viejo cierra las sesiones.
- La ventana de Electron corre aislada y no tiene acceso a los tokens; el de refresco se guarda cifrado en el llavero del sistema.
- Límite de pedidos por IP y por usuario.

## Tests

- **738 tests** de backend, con PostgreSQL y Redis reales (Testcontainers) y las APIs externas simuladas (WireMock).
- **215 tests** de la app y 22 de punta a punta con Playwright sobre Electron.
- Cada push corre todo en GitHub Actions. Si pasa y cambió el backend, se despliega solo; si la versión nueva no responde, vuelve a la anterior.

## Correrlo en local

Hace falta Docker, Java 21, Node 24 y una [clave de la API de Steam](https://steamcommunity.com/dev/apikey).

```bash
cp .env.example .env          # completar DB_PASSWORD, STEAM_API_KEY y JWT_SECRET
docker compose up -d          # PostgreSQL y Redis

cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=web      # API en :8080
./mvnw spring-boot:run -Dspring-boot.run.profiles=worker   # en otra terminal

cd ../desktop
npm install && npm run dev
```

Los embeddings son opcionales: `./scripts/descargar-modelo.sh` baja el modelo. Los tests corren con `./mvnw clean verify` y `npm test`.

## Más detalle

- [Decisiones técnicas](docs/decisiones.md): cada una con el contexto, las alternativas y lo que se midió.
- [Arquitectura](docs/arquitectura.md): módulos y modelo de datos.

Proyecto personal de [Gonzxxr](https://github.com/Gonzxxr), desarrollado con asistencia de IA (Claude Code). No está afiliado a Valve ni a Steam.
