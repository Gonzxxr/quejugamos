package com.gonza.quejugamos.ingestion;

import com.gonza.quejugamos.catalog.PopularitySource;
import com.gonza.quejugamos.catalog.PopularityService;
import com.gonza.quejugamos.identity.Provider;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** Carga una pagina del listado de populares. {@code subject_id} es el numero de pagina (0 = los mas populares). */
@Component
public class CatalogSeedHandler implements SyncJobHandler {

    /** SteamSpy permite un listado "all" por minuto. */
    static final String RATE_LIMIT_KEY = "STEAMSPYALL";
    static final Duration NO_QUOTA_DELAY = Duration.ofSeconds(30);

    /**
     * Nadie espera esta carga y SteamSpy a veces esta caido por horas: despues de los primeros intentos se
     * prueba cada media hora, casi un dia entero (hasta que el planificador la vuelve a encolar).
     */
    static final RetryPolicy RETRY = new RetryPolicy(48, Duration.ofMinutes(30));

    private final PopularitySource source;
    private final PopularityService popularity;
    private final ProviderRateLimiter rateLimiter;

    public CatalogSeedHandler(PopularitySource source, PopularityService popularity, ProviderRateLimiter rateLimiter) {
        this.source = source;
        this.popularity = popularity;
        this.rateLimiter = rateLimiter;
    }

    @Override
    public SyncJobType type() {
        return SyncJobType.CATALOG_SEED;
    }

    @Override
    public RetryPolicy retryPolicy(RetryPolicy configured) {
        return RETRY;
    }

    @Override
    public void handle(ClaimedJob job) {
        if (!rateLimiter.tryAcquire(RATE_LIMIT_KEY)) {
            throw new RateLimitedException(RATE_LIMIT_KEY, NO_QUOTA_DELAY);
        }
        popularity.applyTopPage(Provider.STEAM, source.topByOwners((int) job.subjectId()));
    }
}
