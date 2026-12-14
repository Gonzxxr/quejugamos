package com.gonza.quejugamos.metrics;

import com.gonza.quejugamos.ingestion.SyncJobQueue;
import com.gonza.quejugamos.ingestion.SyncJobType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Seguimiento de la metrica (D-19): una vez por dia sincroniza la biblioteca de quien abrio o eligio un juego en los
 * ultimos 14 dias. Sin esto, saber si lo jugo dependeria de que se acuerde de tocar "Sincronizar". Usa la misma cola
 * y el mismo limite de pedidos a Steam que todo lo demas.
 */
@Component
@Profile("worker")
public class FollowUpSyncScheduler {

    private static final Logger log = LoggerFactory.getLogger(FollowUpSyncScheduler.class);

    private final MetricsService metrics;
    private final SyncJobQueue queue;

    public FollowUpSyncScheduler(MetricsService metrics, SyncJobQueue queue) {
        this.metrics = metrics;
        this.queue = queue;
    }

    @Scheduled(
            initialDelayString = "${quejugamos.worker.follow-up-initial-delay:PT2M}",
            fixedDelayString = "${quejugamos.worker.follow-up-interval:PT6H}")
    public int run() {
        int queued = 0;
        for (long account : metrics.accountsToFollowUp()) {
            if (queue.enqueue(SyncJobType.LIBRARY_SYNC, account, SyncJobQueue.PRIORITY_BACKGROUND)) {
                queued++;
            }
        }
        if (queued > 0) {
            log.info("Seguimiento de la metrica: {} bibliotecas para sincronizar", queued);
        }
        return queued;
    }
}
