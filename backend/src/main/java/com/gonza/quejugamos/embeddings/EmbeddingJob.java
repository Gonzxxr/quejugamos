package com.gonza.quejugamos.embeddings;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** En el worker, cada tanto calcula los vectores de los juegos nuevos o cambiados (D-29). */
@Component
@Profile("worker")
public class EmbeddingJob {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingJob.class);

    private final GameEmbeddingService embeddings;
    private final EmbeddingProperties properties;

    public EmbeddingJob(GameEmbeddingService embeddings, EmbeddingProperties properties) {
        this.embeddings = embeddings;
        this.properties = properties;
    }

    @Scheduled(initialDelayString = "PT2M", fixedDelayString = "PT10M")
    public void run() {
        try {
            int done = embeddings.refresh(properties.perRun());
            if (done > 0) {
                log.info("Embeddings: {} juegos calculados con {}", done, properties.model());
            }
        } catch (RuntimeException e) {
            log.error("Fallo el calculo de embeddings", e);
        }
    }
}
