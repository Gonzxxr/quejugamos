package com.gonza.quejugamos.ingestion;

import com.gonza.quejugamos.catalog.PopularitySource;
import com.gonza.quejugamos.catalog.PopularityService;
import com.gonza.quejugamos.identity.Provider;
import java.time.Duration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Trae tags y resenas de un juego. {@code subject_id} es el id del juego. */
@Component
public class GameTagsHandler implements SyncJobHandler {

    /** SteamSpy permite un pedido por segundo. */
    static final String RATE_LIMIT_KEY = "STEAMSPY";
    static final Duration NO_QUOTA_DELAY = Duration.ofSeconds(2);

    private final JdbcClient jdbc;
    private final PopularitySource source;
    private final PopularityService popularity;
    private final ProviderRateLimiter rateLimiter;

    public GameTagsHandler(JdbcClient jdbc, PopularitySource source, PopularityService popularity, ProviderRateLimiter rateLimiter) {
        this.jdbc = jdbc;
        this.source = source;
        this.popularity = popularity;
        this.rateLimiter = rateLimiter;
    }

    @Override
    public SyncJobType type() {
        return SyncJobType.GAME_TAGS;
    }

    @Override
    public void handle(ClaimedJob job) {
        long gameId = job.subjectId();
        String appId = jdbc.sql("SELECT external_id FROM game_external_id WHERE game_id = :id AND provider = :p")
                .param("id", gameId).param("p", Provider.STEAM.name())
                .query(String.class).optional()
                .orElseThrow(() -> new ExternalApiException("El juego " + gameId + " no tiene id de Steam", false));
        if (!rateLimiter.tryAcquire(RATE_LIMIT_KEY)) {
            throw new RateLimitedException(RATE_LIMIT_KEY, NO_QUOTA_DELAY);
        }
        popularity.applyTags(gameId, source.details(appId));
    }
}
