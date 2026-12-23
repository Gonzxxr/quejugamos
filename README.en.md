<p align="center"><img src="web/icon.png" width="84" alt=""></p>
<h1 align="center">QuéJugamos</h1>
<p align="center">Looks at your whole group's Steam libraries and recommends what to play, with the reason for each game.</p>
<p align="center">
  <a href="https://apps.microsoft.com/detail/9NH7DQHK4ZSS">Microsoft Store</a> ·
  <a href="https://gonzxxr.github.io/quejugamos-releases/">Project page</a> ·
  <a href="README.md">Español</a>
</p>

![Group recommendations, with the reason for each game and its price in pesos](docs/store/capturas/1-para-ustedes.png)

Groups of friends never know what to play: one person doesn't own the game, another can't run it, and a third doesn't like it. QuéJugamos ("what do we play?") combines everyone's library, hours played, PC and budget, and suggests games that work for the whole group.

It is a free desktop app, published on the Microsoft Store, with its backend running in production. The interface is in Spanish.

| Room with friends | For one person |
|---|---|
| ![Room with an invite code and filters](docs/store/capturas/2-sala.png) | ![Individual recommendations](docs/store/capturas/3-para-vos.png) |

*Screenshots use sample data.*

## How it works

```mermaid
flowchart LR
    app["Desktop app<br/>Electron + React"] -->|HTTPS| web["API<br/>Spring Boot, web profile"]
    web --> pg[("PostgreSQL<br/>data and job queue")]
    web --> redis[("Redis<br/>rate limits, one-time codes")]
    worker["Worker<br/>same JAR, worker profile"] --> pg
    worker --> redis
    worker -->|rate limited| ext["Steam, SteamSpy,<br/>exchange rates"]
```

One rule shapes the design: **the API never waits for a third party to make a recommendation**. Steam limits requests and sometimes goes down, so a worker fetches data in the background and recommendations only use what is already stored.

- **Backend:** Java 21, Spring Boot 3, Spring Security, PostgreSQL 16 with Flyway, Redis.
- **Client:** Electron, React and TypeScript.
- **Recommender:** community tags plus embeddings from a local model (`bge-small-en-v1.5` on ONNX Runtime), with no paid AI APIs.
- **Infrastructure:** Linux VPS with systemd and Docker, GitHub Actions for CI and deployment.

## Interesting problems

**A recommendation took half a second.** I measured each stage before changing anything. First I moved the catalog into memory. Then I found that the most expensive part was writing the reasons ("Similar to X") for about 2,900 candidates when only 15 are shown. Building them only for the chosen games, and caching each person's taste, took the heaviest case **from 473 to 97 ms** with identical results. On the server, the API went from about 2 to about 17 recommendations per second. ([D-37 to D-39](docs/decisiones.md))

**The queue served jobs in the wrong order.** Steam returns one game's details every 2 seconds. In a simulation of 600 sign-ups in 4 minutes, only **32 of 600** people had most of their library ready after 90 minutes. Games shared by more people now go first: **586 of 600**, under the same rate limit. ([D-43](docs/decisiones.md))

**The job queue is a PostgreSQL table.** With `FOR UPDATE SKIP LOCKED`, several workers take jobs without colliding, and if one dies another picks up its work. At this volume, Kafka would have been one more thing to run with nothing in return.

**How do you know recommendations got better?** An offline evaluation hides a game the person has played for 10 hours or more and checks where the engine ranks it. I used it to choose the mix of tags, embeddings and popularity: the hidden game went from the 68th to the 84th percentile. The sample is small (74 cases from 3 people), so it is a signal, not proof. ([D-29](docs/decisiones.md))

**A failure nobody saw.** A provider started returning errors with status 200, and the nightly load failed silently. Besides fixing it, I added phone alerts and an external heartbeat that also detects the whole server going down. ([D-44](docs/decisiones.md)) Trends (latency, queue, external APIs) live in a Prometheus and Grafana dashboard. ([D-45](docs/decisiones.md))

## Security

- Steam login through OpenID: the app never sees the password.
- Refresh tokens rotate on every use, and reusing an old one closes the sessions.
- The Electron window is isolated and cannot reach the tokens; the refresh token is stored encrypted in the system keychain.
- Rate limits per IP and per user.

## Tests

- **718 backend tests**, with real PostgreSQL and Redis (Testcontainers) and simulated external APIs (WireMock).
- **196 app tests** and 18 end-to-end tests with Playwright on Electron.
- Every push runs everything on GitHub Actions. If it passes and the backend changed, it deploys automatically; if the new version doesn't respond, it rolls back.

## Running it locally

You need Docker, Java 21, Node 24 and a [Steam API key](https://steamcommunity.com/dev/apikey).

```bash
cp .env.example .env          # fill in DB_PASSWORD, STEAM_API_KEY and JWT_SECRET
docker compose up -d          # PostgreSQL and Redis

cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=web      # API on :8080
./mvnw spring-boot:run -Dspring-boot.run.profiles=worker   # in another terminal

cd ../desktop
npm install && npm run dev
```

Embeddings are optional: `./scripts/descargar-modelo.sh` downloads the model. Run the tests with `./mvnw clean verify` and `npm test`.

## More detail (in Spanish)

- [Technical decisions](docs/decisiones.md): each with its context, alternatives and measurements.
- [Architecture](docs/arquitectura.md): modules and data model.

Personal project by [Gonzxxr](https://github.com/Gonzxxr), developed with AI assistance (Claude Code). Not affiliated with Valve or Steam.
