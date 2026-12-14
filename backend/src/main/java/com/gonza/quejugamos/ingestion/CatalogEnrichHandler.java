package com.gonza.quejugamos.ingestion;

import com.gonza.quejugamos.catalog.CatalogEnrichmentService;
import com.gonza.quejugamos.catalog.CatalogEntry;
import com.gonza.quejugamos.catalog.CatalogSource;
import com.gonza.quejugamos.identity.Provider;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Trae la ficha de un juego de la tienda y la guarda. {@code subject_id} es el id del juego. */
@Component
public class CatalogEnrichHandler implements SyncJobHandler {

    /** Nombre del limite en la configuracion: la tienda de Steam tiene un cupo distinto al de la API de bibliotecas. */
    static final String RATE_LIMIT_KEY = "STEAMSTORE";
    static final Duration NO_QUOTA_DELAY = Duration.ofSeconds(5);

    private final JdbcClient jdbc;
    private final ProviderRateLimiter rateLimiter;
    private final CatalogEnrichmentService enrichment;
    private final List<CatalogSource> sources;

    public CatalogEnrichHandler(
            JdbcClient jdbc,
            ProviderRateLimiter rateLimiter,
            CatalogEnrichmentService enrichment,
            List<CatalogSource> sources) {
        this.jdbc = jdbc;
        this.rateLimiter = rateLimiter;
        this.enrichment = enrichment;
        this.sources = sources;
    }

    @Override
    public SyncJobType type() {
        return SyncJobType.CATALOG_ENRICH;
    }

    @Override
    public void handle(ClaimedJob job) {
        long gameId = job.subjectId();
        // Por ahora solo hay catalogo de Steam; cuando haya otras plataformas se elegira la fuente por proveedor.
        String externalId = jdbc.sql("SELECT external_id FROM game_external_id WHERE game_id = :id AND provider = :p")
                .param("id", gameId)
                .param("p", Provider.STEAM.name())
                .query(String.class)
                .optional()
                .orElseThrow(() -> new ExternalApiException("El juego " + gameId + " no tiene id de Steam", false));
        CatalogSource source = sources.stream()
                .filter(s -> s.provider() == Provider.STEAM)
                .findFirst()
                .orElseThrow(() -> new ExternalApiException("No hay fuente de catalogo para Steam", false));

        if (!rateLimiter.tryAcquire(RATE_LIMIT_KEY)) {
            throw new RateLimitedException(RATE_LIMIT_KEY, NO_QUOTA_DELAY);
        }
        Optional<CatalogEntry> entry = source.fetch(externalId);
        enrichment.apply(gameId, entry);
    }
}
