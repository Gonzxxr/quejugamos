package com.gonza.quejugamos.maintenance;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Tareas de mantenimiento de la base:
 * <ul>
 *   <li>crear con anticipacion las particiones mensuales de {@code playtime_snapshot};</li>
 *   <li>borrar trabajos viejos de la cola, que si no crece sin limite.</li>
 * </ul>
 * Cada tarea toma un advisory lock, asi dos workers no la hacen a la vez.
 */
@Service
public class MaintenanceService {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceService.class);

    /** Meses hacia adelante que tienen que tener particion creada. */
    static final int MONTHS_AHEAD = 3;
    static final int DONE_RETENTION_DAYS = 7;
    static final int FAILED_RETENTION_DAYS = 30;
    private static final int DELETE_BATCH = 10_000;
    private static final long LOCK_PARTITIONS = 7_101;
    private static final long LOCK_JOB_CLEANUP = 7_102;

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;

    public MaintenanceService(JdbcClient jdbc, TransactionTemplate tx, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
    }

    /** Asegura particiones para el mes actual y los {@value #MONTHS_AHEAD} siguientes. */
    public void ensureUpcomingPartitions() {
        YearMonth current = YearMonth.from(LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC));
        for (int i = 0; i <= MONTHS_AHEAD; i++) {
            ensurePartition(current.plusMonths(i));
        }
    }

    /**
     * Crea la particion del mes si no existe. Si mientras tanto cayeron filas de ese mes en la particion
     * DEFAULT (porque el mantenimiento no corrio a tiempo), se mueven a la particion nueva: Postgres no deja
     * crearla mientras la DEFAULT tenga filas de ese rango.
     *
     * @return true si la creo
     */
    public boolean ensurePartition(YearMonth month) {
        String name = "playtime_snapshot_%04d_%02d".formatted(month.getYear(), month.getMonthValue());
        // Los limites se escriben como literales porque el DDL no acepta parametros; salen de un YearMonth,
        // nunca de datos del usuario.
        String from = month.atDay(1).toString();
        String to = month.plusMonths(1).atDay(1).toString();

        Boolean created = tx.execute(status -> {
            if (!tryLock(LOCK_PARTITIONS)) {
                return false;
            }
            Boolean exists = jdbc.sql("SELECT to_regclass(:name) IS NOT NULL").param("name", name)
                    .query(Boolean.class).single();
            if (exists) {
                return false;
            }
            jdbc.sql("CREATE TABLE " + name + " (LIKE playtime_snapshot INCLUDING DEFAULTS INCLUDING CONSTRAINTS)").update();
            int moved = jdbc.sql("""
                    WITH moved AS (
                        DELETE FROM playtime_snapshot_default
                        WHERE taken_on >= CAST(:from AS date) AND taken_on < CAST(:to AS date)
                        RETURNING *)
                    INSERT INTO %s SELECT * FROM moved
                    """.formatted(name))
                    .param("from", from).param("to", to).update();
            jdbc.sql("ALTER TABLE playtime_snapshot ATTACH PARTITION " + name
                    + " FOR VALUES FROM ('" + from + "') TO ('" + to + "')").update();
            if (moved > 0) {
                log.warn("Particion {} creada tarde: se movieron {} filas desde la DEFAULT", name, moved);
            }
            return true;
        });
        return Boolean.TRUE.equals(created);
    }

    /**
     * Borra los trabajos terminados hace mas de {@value #DONE_RETENTION_DAYS} dias y los fallidos hace mas de
     * {@value #FAILED_RETENTION_DAYS} (estos se guardan mas para poder investigarlos). Borra en tandas para no
     * bloquear la tabla mucho tiempo. @return cuantos borro
     */
    public int cleanUpOldJobs() {
        int total = 0;
        int deleted;
        do {
            Integer batch = tx.execute(status -> {
                if (!tryLock(LOCK_JOB_CLEANUP)) {
                    return 0;
                }
                return jdbc.sql("""
                        DELETE FROM sync_job WHERE id IN (
                            SELECT id FROM sync_job
                            WHERE (status = 'DONE' AND updated_at < now() - make_interval(days => :doneDays))
                               OR (status = 'FAILED' AND updated_at < now() - make_interval(days => :failedDays))
                            LIMIT :batch)
                        """)
                        .param("doneDays", DONE_RETENTION_DAYS)
                        .param("failedDays", FAILED_RETENTION_DAYS)
                        .param("batch", DELETE_BATCH)
                        .update();
            });
            deleted = batch == null ? 0 : batch;
            total += deleted;
        } while (deleted == DELETE_BATCH);
        return total;
    }

    /** Recalcula cuantos usuarios tienen cada juego. CONCURRENTLY: las lecturas siguen mientras tanto. */
    public void refreshPopularity() {
        jdbc.sql("REFRESH MATERIALIZED VIEW CONCURRENTLY game_popularity").update();
    }

    private boolean tryLock(long key) {
        return jdbc.sql("SELECT pg_try_advisory_xact_lock(:k)").param("k", key).query(Boolean.class).single();
    }
}
