package com.gonza.quejugamos.pricing;

import com.gonza.quejugamos.ingestion.ProviderRateLimiter;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tareas periodicas de precios en el worker: la cotizacion del dolar (cada hora) y los precios de los juegos
 * mas relevantes (cada 6 horas, en lotes), para enterarse de las ofertas sin esperar los 30 dias de la ficha.
 */
@Component
@Profile("worker")
public class PricingJobs {

    private static final Logger log = LoggerFactory.getLogger(PricingJobs.class);
    static final String RATE_LIMIT_KEY = "STEAMSTORE";
    private static final long WAIT_FOR_QUOTA_MS = 2_000;
    private static final int MAX_WAITS_PER_BATCH = 60;

    private final JdbcClient jdbc;
    private final PriceSource prices;
    private final PriceStore store;
    private final PriceService priceService;
    private final DolarApiFxSource fx;
    private final ProviderRateLimiter rateLimiter;
    private final PricingProperties properties;

    public PricingJobs(JdbcClient jdbc, PriceSource prices, PriceStore store, PriceService priceService,
            DolarApiFxSource fx, ProviderRateLimiter rateLimiter, PricingProperties properties) {
        this.jdbc = jdbc;
        this.prices = prices;
        this.store = store;
        this.priceService = priceService;
        this.fx = fx;
        this.rateLimiter = rateLimiter;
        this.properties = properties;
    }

    @Scheduled(initialDelayString = "${quejugamos.worker.fx-refresh-initial-delay}", fixedDelayString = "PT1H")
    public void refreshFx() {
        try {
            if (priceService.recordRate(DolarApiFxSource.SOURCE, fx.officialSell())) {
                log.info("Cotizacion del dolar actualizada");
            }
        } catch (RuntimeException e) {
            log.warn("No se pudo actualizar la cotizacion: {}", e.getMessage());
        }
    }

    @Scheduled(initialDelayString = "${quejugamos.worker.price-refresh-initial-delay}", fixedDelayString = "PT6H")
    public void refreshPrices() {
        refreshPrices(properties.refreshMaxGames());
    }

    /** @return cuantos juegos actualizo */
    public int refreshPrices(int maxGames) {
        List<Row> due = jdbc.sql("""
                SELECT g.id, e.external_id FROM game g
                JOIN game_external_id e ON e.game_id = g.id AND e.provider = 'STEAM'
                LEFT JOIN price_current p ON p.game_id = g.id AND p.region = :r
                LEFT JOIN game_popularity pop ON pop.game_id = g.id
                WHERE g.enrichment_status = 'ENRICHED' AND g.kind = 'GAME' AND NOT g.is_free
                  AND (p.updated_at IS NULL OR p.updated_at < now() - interval '20 hours')
                ORDER BY COALESCE(pop.owners, 0) DESC, g.owners_estimate DESC NULLS LAST, g.id
                LIMIT :max
                """)
                .param("r", properties.region()).param("max", maxGames)
                .query((rs, i) -> new Row(rs.getLong("id"), rs.getString("external_id")))
                .list();
        int updated = 0;
        for (int from = 0; from < due.size(); from += prices.maxBatch()) {
            List<Row> batch = due.subList(from, Math.min(from + prices.maxBatch(), due.size()));
            if (!waitForQuota()) {
                log.warn("Precios: sin cupo en la tienda, se sigue en la proxima pasada");
                break;
            }
            try {
                Map<String, PriceLookup> result = prices.prices(batch.stream().map(Row::externalId).toList());
                for (Row row : batch) {
                    PriceLookup lookup = result.get(row.externalId());
                    if (lookup != null && lookup.status() != PriceLookup.Status.UNAVAILABLE) {
                        store.apply(row.gameId(), properties.region(), lookup);
                        updated++;
                    }
                }
            } catch (RuntimeException e) {
                log.warn("Precios: fallo un lote ({}), se sigue con el proximo", e.getMessage());
            }
        }
        return updated;
    }

    private boolean waitForQuota() {
        for (int i = 0; i < MAX_WAITS_PER_BATCH; i++) {
            if (rateLimiter.tryAcquire(RATE_LIMIT_KEY)) {
                return true;
            }
            try {
                Thread.sleep(WAIT_FOR_QUOTA_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    private record Row(long gameId, String externalId) {
    }
}
