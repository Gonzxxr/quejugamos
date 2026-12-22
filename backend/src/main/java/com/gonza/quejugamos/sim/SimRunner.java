package com.gonza.quejugamos.sim;

import com.gonza.quejugamos.ingestion.SyncJobQueue;
import com.gonza.quejugamos.ingestion.SyncJobType;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Simulacion de una avalancha de altas (perfil {@code sim}, junto con {@code worker}): da de alta {@code sim.users}
 * cuentas falsas a {@code sim.rate} por segundo como lo hace el login ({@code AuthService.register}: usuario, cuenta y
 * sincronizacion con prioridad interactiva), y mide en tiempo real,
 * con la cola, el worker y los limites de pedidos de siempre (las fuentes de Steam son {@link SimSteam}).
 *
 * <p>Por persona: cuanto tarda en tener la biblioteca y en tener el {@value #COVERAGE}% de sus juegos con ficha y tags.
 * Cada {@value #TICK_SECONDS} s anota la cola en {@code sim.out}. Solo numeros agregados: las cuentas son inventadas.
 * Correr SIEMPRE contra una base aparte, nunca la de produccion ni la de desarrollo.
 */
@Component
@Profile("sim")
public class SimRunner implements CommandLineRunner {

    static final String PREFIX = "sim-";
    static final int COVERAGE = 80;
    static final int TICK_SECONDS = 10;

    private final SyncJobQueue queue;
    private final JdbcClient jdbc;
    private final int users;
    private final double rate;
    private final Duration timeout;
    private final Path out;

    public SimRunner(SyncJobQueue queue, JdbcClient jdbc, @Value("${sim.users:600}") int users,
            @Value("${sim.rate:2.78}") double rate, @Value("${sim.timeout:PT90M}") Duration timeout,
            @Value("${sim.out:sim.csv}") Path out) {
        this.queue = queue;
        this.jdbc = jdbc;
        this.users = users;
        this.rate = rate;
        this.timeout = timeout;
        this.out = out;
    }

    @Override
    public void run(String... args) throws Exception {
        String db = jdbc.sql("SELECT current_database()").query(String.class).single();
        if (!db.startsWith("qj_sim")) {
            throw new IllegalStateException("La simulacion solo corre en una base qj_sim*, no en " + db);
        }
        long start = System.currentTimeMillis();
        Map<String, Long> arrival = new HashMap<>();
        Map<String, Long> synced = new HashMap<>();
        Map<String, Long> covered = new HashMap<>();
        Thread arrivals = new Thread(() -> {
            for (int i = 0; i < users; i++) {
                String steamId = PREFIX + String.format("%08d", i);
                long due = start + Math.round(i * 1000 / rate);
                sleepUntil(due);
                register(steamId);
                synchronized (arrival) {
                    arrival.put(steamId, System.currentTimeMillis() - start);
                }
            }
        }, "sim-altas");
        arrivals.start();

        try (PrintWriter csv = new PrintWriter(Files.newBufferedWriter(out))) {
            csv.println("segundo,altas,con_biblioteca,con_80_fichas,cola_altas,cola_fichas,cola_tags,cola_otros");
            long deadline = start + timeout.toMillis();
            while (System.currentTimeMillis() < deadline) {
                Thread.sleep(TICK_SECONDS * 1000L);
                long now = System.currentTimeMillis() - start;
                for (String id : jdbc.sql("SELECT external_id FROM linked_account WHERE external_id LIKE :p AND last_synced_at IS NOT NULL")
                        .param("p", PREFIX + "%").query(String.class).list()) {
                    synced.putIfAbsent(id, now);
                }
                jdbc.sql("""
                        SELECT la.external_id,
                               100.0 * count(*) FILTER (WHERE g.enrichment_status <> 'PENDING' AND g.tags_status <> 'PENDING') / count(*)
                        FROM linked_account la
                        JOIN library_entry le ON le.user_id = la.user_id
                        JOIN game g ON g.id = le.game_id
                        WHERE la.external_id LIKE :p AND la.last_synced_at IS NOT NULL
                        GROUP BY la.external_id
                        """).param("p", PREFIX + "%").query(rs -> {
                    if (rs.getDouble(2) >= COVERAGE) {
                        covered.putIfAbsent(rs.getString(1), now);
                    }
                });
                Map<String, Long> queue = new HashMap<>();
                jdbc.sql("SELECT type, count(*) FROM sync_job WHERE status IN ('PENDING','RUNNING') GROUP BY type")
                        .query(rs -> {
                            queue.put(rs.getString(1), rs.getLong(2));
                        });
                int arrived;
                synchronized (arrival) {
                    arrived = arrival.size();
                }
                long others = queue.entrySet().stream()
                        .filter(e -> !List.of("LIBRARY_SYNC", "CATALOG_ENRICH", "GAME_TAGS").contains(e.getKey()))
                        .mapToLong(Map.Entry::getValue).sum();
                String line = "%d,%d,%d,%d,%d,%d,%d,%d".formatted(now / 1000, arrived, synced.size(), covered.size(),
                        queue.getOrDefault("LIBRARY_SYNC", 0L), queue.getOrDefault("CATALOG_ENRICH", 0L),
                        queue.getOrDefault("GAME_TAGS", 0L), others);
                csv.println(line);
                csv.flush();
                System.out.println("[sim] " + line);
                if (arrived == users && covered.size() == users) {
                    break;
                }
            }
        }
        summary("biblioteca", arrival, synced);
        summary("80% de fichas", arrival, covered);
        System.exit(0);
    }

    /** Lo mismo que {@code AuthService.register}. */
    private void register(String steamId) {
        long userId = jdbc.sql("INSERT INTO app_user (display_name) VALUES (:n) RETURNING id")
                .param("n", "Jugador " + steamId.substring(steamId.length() - 4)).query(Long.class).single();
        long accountId = jdbc.sql("INSERT INTO linked_account (user_id, provider, external_id) VALUES (:u, 'STEAM', :e) RETURNING id")
                .param("u", userId).param("e", steamId).query(Long.class).single();
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, SyncJobQueue.PRIORITY_INTERACTIVE);
    }

    private void summary(String what, Map<String, Long> arrival, Map<String, Long> done) {
        List<Long> waits = new ArrayList<>();
        done.forEach((id, t) -> waits.add(t - arrival.getOrDefault(id, t)));
        waits.sort(Long::compare);
        if (waits.isEmpty()) {
            System.out.printf("[sim] %s: nadie llego (de %d)%n", what, users);
            return;
        }
        System.out.printf("[sim] %s: %d de %d; espera p50 %ds, p90 %ds, max %ds%n", what, waits.size(), users,
                waits.get(waits.size() / 2) / 1000, waits.get(waits.size() * 9 / 10) / 1000, waits.get(waits.size() - 1) / 1000);
    }

    private static void sleepUntil(long due) {
        long wait = due - System.currentTimeMillis();
        if (wait > 0) {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
