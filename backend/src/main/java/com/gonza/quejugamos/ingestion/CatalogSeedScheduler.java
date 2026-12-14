package com.gonza.quejugamos.ingestion;

import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Una vez por dia encola la carga de los juegos mas populares (las primeras N paginas de 1000). Asi el
 * catalogo tiene juegos para descubrir aunque nadie los tenga en su biblioteca.
 */
@Component
@Profile("worker")
public class CatalogSeedScheduler {

    private final SyncJobQueue queue;
    private final WorkerProperties properties;

    public CatalogSeedScheduler(SyncJobQueue queue, WorkerProperties properties) {
        this.queue = queue;
        this.properties = properties;
    }

    @Scheduled(
            initialDelayString = "${quejugamos.worker.catalog-seed-initial-delay}",
            fixedDelayString = "${quejugamos.worker.catalog-seed-interval}")
    public void seed() {
        for (int page = 0; page < properties.catalogSeedPages(); page++) {
            queue.enqueue(SyncJobType.CATALOG_SEED, page, SyncJobQueue.PRIORITY_BACKGROUND);
        }
    }
}
