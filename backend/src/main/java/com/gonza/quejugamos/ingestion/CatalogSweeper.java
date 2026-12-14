package com.gonza.quejugamos.ingestion;

import com.gonza.quejugamos.catalog.CatalogEnrichmentPlanner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cada tanto busca juegos sin ficha o con ficha vieja y los encola, empezando por los mas populares.
 * Cubre lo que el sync de bibliotecas no encolo (juegos cargados antes de existir el enriquecimiento, fichas
 * que envejecieron, trabajos fallidos) sin que nadie tenga que pedirlo.
 */
@Component
@Profile("worker")
public class CatalogSweeper {

    private static final Logger log = LoggerFactory.getLogger(CatalogSweeper.class);

    private final CatalogEnrichmentPlanner planner;
    private final WorkerProperties properties;

    public CatalogSweeper(CatalogEnrichmentPlanner planner, WorkerProperties properties) {
        this.planner = planner;
        this.properties = properties;
    }

    @Scheduled(
            initialDelayString = "${quejugamos.worker.catalog-sweep-interval}",
            fixedDelayString = "${quejugamos.worker.catalog-sweep-interval}")
    public void sweep() {
        int created = planner.enqueueMostOwned(properties.catalogSweepBatch(), SyncJobQueue.PRIORITY_CATALOG_SWEEP);
        if (created > 0) {
            log.info("Catalogo: {} juegos encolados para enriquecer", created);
        }
    }
}
