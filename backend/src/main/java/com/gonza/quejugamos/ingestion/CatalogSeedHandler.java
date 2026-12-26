package com.gonza.quejugamos.ingestion;

import com.gonza.quejugamos.catalog.PopularityService;
import com.gonza.quejugamos.catalog.TopSellersSource;
import com.gonza.quejugamos.identity.Provider;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** Suma al catalogo una pagina de los mas vendidos de Steam. {@code subject_id} es el numero de pagina (0 = los primeros). */
@Component
public class CatalogSeedHandler implements SyncJobHandler {

    /** Sale de la tienda, asi que comparte el cupo con las fichas. */
    static final String RATE_LIMIT_KEY = CatalogEnrichHandler.RATE_LIMIT_KEY;
    static final Duration NO_QUOTA_DELAY = CatalogEnrichHandler.NO_QUOTA_DELAY;

    /**
     * Nadie espera esta carga y la fuente puede estar caida por horas: despues de los primeros intentos se
     * prueba cada media hora, casi un dia entero (hasta que el planificador la vuelve a encolar).
     */
    static final RetryPolicy RETRY = new RetryPolicy(48, Duration.ofMinutes(30));

    private final TopSellersSource source;
    private final PopularityService popularity;
    private final ProviderRateLimiter rateLimiter;

    public CatalogSeedHandler(TopSellersSource source, PopularityService popularity, ProviderRateLimiter rateLimiter) {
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
        popularity.addListed(Provider.STEAM, source.topSellers((int) job.subjectId()));
    }
}
