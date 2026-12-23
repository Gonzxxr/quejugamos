package com.gonza.quejugamos.ingestion;

import com.gonza.quejugamos.common.NotFoundException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.lang.management.ManagementFactory;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Toma trabajos de la cola y los ejecuta. Solo corre con el perfil "worker". */
@Component
@Profile("worker")
public class SyncWorker {

    private static final Logger log = LoggerFactory.getLogger(SyncWorker.class);

    private final SyncJobQueue queue;
    private final WorkerProperties properties;
    private final MeterRegistry meters;
    private final Map<SyncJobType, SyncJobHandler> handlers = new EnumMap<>(SyncJobType.class);
    private final String workerId = ManagementFactory.getRuntimeMXBean().getName();

    public SyncWorker(SyncJobQueue queue, WorkerProperties properties, List<SyncJobHandler> handlerList, MeterRegistry meters) {
        this.queue = queue;
        this.properties = properties;
        this.meters = meters;
        handlerList.forEach(h -> handlers.put(h.type(), h));
    }

    @Scheduled(
            initialDelayString = "${quejugamos.worker.poll-interval}",
            fixedDelayString = "${quejugamos.worker.poll-interval}")
    public void poll() {
        for (int i = 0; i < properties.maxJobsPerPoll(); i++) {
            if (!processOne()) {
                return;
            }
        }
    }

    /** Un tipo que no existe (por ejemplo, de una version vieja o nueva del codigo) no tiene handler; reintentarlo no lo arregla. */
    private SyncJobHandler handlerFor(String type) {
        try {
            return handlers.get(SyncJobType.valueOf(type));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Procesa un trabajo. Devuelve false si no habia ninguno disponible. */
    public boolean processOne() {
        Optional<ClaimedJob> claimed = queue.claimNext(workerId, properties.lockDuration());
        if (claimed.isEmpty()) {
            return false;
        }
        ClaimedJob job = claimed.get();
        SyncJobHandler handler = handlerFor(job.type());
        if (handler == null) {
            queue.failPermanently(job.id(), "Tipo de trabajo sin handler: " + job.type());
            return true;
        }
        Timer.Sample sample = Timer.start(meters);
        String outcome = run(job, handler);
        sample.stop(meters.timer("quejugamos.jobs", "type", job.type(), "outcome", outcome));
        return true;
    }

    /** Ejecuta el trabajo, lo deja en la cola como corresponda y devuelve como termino, para las metricas (D-45). */
    private String run(ClaimedJob job, SyncJobHandler handler) {
        RetryPolicy retry = handler.retryPolicy(RetryPolicy.attempts(properties.maxAttempts()));
        try {
            handler.handle(job);
            queue.complete(job.id());
            return "done";
        } catch (NotFoundException e) {
            // La cuenta o el juego ya no existen: reintentar no lo va a arreglar.
            queue.failPermanently(job.id(), e.getMessage());
            return "failed";
        } catch (RateLimitedException e) {
            queue.reschedule(job, e.retryAfter());
            return "rate_limited";
        } catch (ExternalApiException e) {
            log.warn("Trabajo {} ({}) fallo: {}", job.id(), job.type(), e.getMessage());
            if (e.isRetryable()) {
                return queue.fail(job, e.getMessage(), retry) ? "retried" : "failed";
            }
            queue.failPermanently(job.id(), e.getMessage());
            return "failed";
        } catch (RuntimeException e) {
            log.error("Trabajo {} ({}) fallo con un error inesperado", job.id(), job.type(), e);
            return queue.fail(job, e.getClass().getSimpleName() + ": " + e.getMessage(), retry) ? "retried" : "failed";
        }
    }
}
