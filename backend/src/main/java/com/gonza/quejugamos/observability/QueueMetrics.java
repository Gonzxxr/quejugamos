package com.gonza.quejugamos.observability;

import com.gonza.quejugamos.ingestion.SyncJobType;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.HashMap;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Como viene la cola (D-45). Se lee la base cada tanto y no en cada lectura de Prometheus: asi una base lenta no
 * deja sin responder al resto de las metricas. Si la lectura falla, los valores quedan vacios (NaN) en vez de viejos.
 */
@Component
@Profile("worker")
public class QueueMetrics {

    private static final Logger log = LoggerFactory.getLogger(QueueMetrics.class);

    private record TypeStats(long pending, long running, double oldestSeconds) {
        static final TypeStats EMPTY = new TypeStats(0, 0, 0);
    }

    private record Snapshot(Map<String, TypeStats> types, long games) {
    }

    private final JdbcClient jdbc;
    private volatile Snapshot snapshot;

    public QueueMetrics(JdbcClient jdbc, MeterRegistry registry) {
        this.jdbc = jdbc;
        for (SyncJobType type : SyncJobType.values()) {
            Gauge.builder("quejugamos.queue.jobs", () -> value(type, TypeStats::pending))
                    .tag("type", type.name()).tag("status", "pending").register(registry);
            Gauge.builder("quejugamos.queue.jobs", () -> value(type, TypeStats::running))
                    .tag("type", type.name()).tag("status", "running").register(registry);
            Gauge.builder("quejugamos.queue.oldest", () -> value(type, TypeStats::oldestSeconds))
                    .description("Hace cuanto se encolo el trabajo pendiente mas viejo")
                    .baseUnit("seconds").tag("type", type.name()).register(registry);
        }
        Gauge.builder("quejugamos.catalog.games", () -> snapshot == null ? Double.NaN : snapshot.games()).register(registry);
    }

    private double value(SyncJobType type, ToDoubleFunction<TypeStats> field) {
        Snapshot current = snapshot;
        return current == null ? Double.NaN
                : field.applyAsDouble(current.types().getOrDefault(type.name(), TypeStats.EMPTY));
    }

    @Scheduled(
            initialDelayString = "${quejugamos.metrics.queue-interval}",
            fixedDelayString = "${quejugamos.metrics.queue-interval}")
    public void refresh() {
        try {
            Map<String, TypeStats> types = new HashMap<>();
            jdbc.sql("""
                    SELECT type,
                           count(*) FILTER (WHERE status = 'PENDING') AS pending,
                           count(*) FILTER (WHERE status = 'RUNNING') AS running,
                           coalesce(extract(epoch FROM now() - min(created_at) FILTER (WHERE status = 'PENDING')), 0) AS oldest
                    FROM sync_job WHERE status IN ('PENDING', 'RUNNING') GROUP BY type
                    """)
                    .query(rs -> {
                        types.put(rs.getString("type"),
                                new TypeStats(rs.getLong("pending"), rs.getLong("running"), rs.getDouble("oldest")));
                    });
            snapshot = new Snapshot(types, jdbc.sql("SELECT count(*) FROM game").query(Long.class).single());
        } catch (RuntimeException e) {
            snapshot = null;
            log.warn("No se pudo medir la cola: {}", e.getMessage());
        }
    }
}
