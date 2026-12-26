package com.gonza.quejugamos.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.gonza.quejugamos.ingestion.ExternalApiException;
import com.gonza.quejugamos.ingestion.ProviderRateLimiter;
import com.gonza.quejugamos.ingestion.SyncJobQueue;
import com.gonza.quejugamos.ingestion.SyncJobType;
import com.gonza.quejugamos.ingestion.SyncWorker;
import com.gonza.quejugamos.ingestion.steam.SteamTopSellersSource;
import com.gonza.quejugamos.support.IntegrationTestBase;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@ActiveProfiles("worker")
class WorkerMetricsTest extends IntegrationTestBase {

    @Autowired
    SyncWorker worker;

    @Autowired
    SyncJobQueue queue;

    @Autowired
    QueueMetrics queueMetrics;

    @Autowired
    MeterRegistry meters;

    @MockitoBean
    SteamTopSellersSource topSellers;

    @MockitoBean
    ProviderRateLimiter rateLimiter;

    @BeforeEach
    void allowCalls() {
        when(rateLimiter.tryAcquire(anyString())).thenReturn(true);
    }

    private long finished(String outcome) {
        Timer timer = meters.find("quejugamos.jobs").tags("type", "CATALOG_SEED", "outcome", outcome).timer();
        return timer == null ? 0 : timer.count();
    }

    private double gauge(String name, String... tags) {
        return meters.get(name).tags(tags).gauge().value();
    }

    @Test
    void countsHowEachJobEnds() {
        long done = finished("done");
        long retried = finished("retried");
        long failed = finished("failed");
        long limited = finished("rate_limited");

        when(topSellers.topSellers(anyInt())).thenReturn(List.of());
        queue.enqueue(SyncJobType.CATALOG_SEED, 0, 5);
        worker.processOne();

        when(topSellers.topSellers(anyInt())).thenThrow(new ExternalApiException("saturado", true));
        queue.enqueue(SyncJobType.CATALOG_SEED, 1, 5);
        worker.processOne();

        // El mismo error, pero en el ultimo intento permitido: ya no se reintenta.
        jdbc.update("UPDATE sync_job SET attempts = 1000, run_after = now() WHERE status = 'PENDING'");
        worker.processOne();

        when(rateLimiter.tryAcquire(anyString())).thenReturn(false);
        queue.enqueue(SyncJobType.CATALOG_SEED, 2, 5);
        worker.processOne();

        assertThat(finished("done") - done).isEqualTo(1);
        assertThat(finished("retried") - retried).isEqualTo(1);
        assertThat(finished("failed") - failed).isEqualTo(1);
        assertThat(finished("rate_limited") - limited).isEqualTo(1);
    }

    @Test
    void measuresTheQueueAndTheCatalog() {
        jdbc.update("INSERT INTO game (name) VALUES ('Hades'), ('Celeste')");
        jdbc.update("INSERT INTO sync_job (type, subject_id, priority, status, created_at) VALUES "
                + "('GAME_TAGS', 1, 5, 'PENDING', now() - interval '1 hour'), ('GAME_TAGS', 2, 5, 'PENDING', now()), "
                + "('GAME_TAGS', 3, 5, 'RUNNING', now() - interval '9 hours'), ('GAME_TAGS', 4, 5, 'DONE', now() - interval '9 hours')");

        queueMetrics.refresh();

        assertThat(gauge("quejugamos.queue.jobs", "type", "GAME_TAGS", "status", "pending")).isEqualTo(2);
        assertThat(gauge("quejugamos.queue.jobs", "type", "GAME_TAGS", "status", "running")).isEqualTo(1);
        assertThat(gauge("quejugamos.queue.oldest", "type", "GAME_TAGS")).isBetween(3599.0, 3700.0);
        assertThat(gauge("quejugamos.queue.jobs", "type", "LIBRARY_SYNC", "status", "pending")).isZero();
        assertThat(gauge("quejugamos.queue.oldest", "type", "LIBRARY_SYNC")).isZero();
        assertThat(gauge("quejugamos.catalog.games")).isEqualTo(2);
    }
}
