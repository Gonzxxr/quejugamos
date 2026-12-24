package com.gonza.quejugamos.ingestion;

import java.time.Duration;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cola de trabajos sobre Postgres. Varios workers pueden tomar trabajos a la vez sin pisarse
 * gracias a {@code FOR UPDATE SKIP LOCKED}.
 */
@Component
public class SyncJobQueue {

    /** Prioridad de un usuario esperando el resultado. */
    public static final int PRIORITY_INTERACTIVE = 1;
    /** Nombre, avatar y amigos: usan el mismo cupo de Steam que las bibliotecas, asi que van despues (D-48). */
    public static final int PRIORITY_ACCOUNT_EXTRAS = 2;
    /** Juegos recien aparecidos en la biblioteca de un usuario que esta esperando verla completa. */
    public static final int PRIORITY_CATALOG_FOR_USER = 3;
    /** Prioridad de un refresco de fondo. */
    public static final int PRIORITY_BACKGROUND = 5;
    /** Barrido periodico del catalogo: lo menos urgente. */
    public static final int PRIORITY_CATALOG_SWEEP = 6;

    private static final long BACKOFF_BASE_SECONDS = 30;

    private final JdbcClient jdbc;

    public SyncJobQueue(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Encola un trabajo. Si ya hay uno igual pendiente o en curso no crea otro, pero le sube la prioridad si este
     * es mas urgente: quien pide su biblioteca no espera detras del refresco de fondo que ya estaba (D-48).
     *
     * @return true si se creo uno nuevo
     */
    @Transactional
    public boolean enqueue(SyncJobType type, long subjectId, int priority) {
        return jdbc.sql("""
                INSERT INTO sync_job (type, subject_id, priority)
                VALUES (:type, :subject, :priority)
                ON CONFLICT (type, subject_id) WHERE status IN ('PENDING', 'RUNNING')
                    DO UPDATE SET priority = EXCLUDED.priority, updated_at = now()
                    WHERE sync_job.priority > EXCLUDED.priority
                RETURNING xmax = 0
                """)
                .param("type", type.name())
                .param("subject", subjectId)
                .param("priority", priority)
                .query(Boolean.class).optional().orElse(false);
    }

    /**
     * Toma el proximo trabajo disponible: el pendiente que ya puede correr, o uno "en curso" cuyo
     * worker murio (se le vencio el bloqueo). Es una sola sentencia, asi que es atomica.
     */
    @Transactional
    public Optional<ClaimedJob> claimNext(String workerId, Duration lockDuration) {
        return jdbc.sql("""
                UPDATE sync_job SET
                    status = 'RUNNING',
                    locked_by = :worker,
                    locked_until = now() + make_interval(secs => :lockSeconds),
                    attempts = attempts + 1,
                    updated_at = now()
                WHERE id = (
                    SELECT id FROM sync_job
                    WHERE (status = 'PENDING' AND run_after <= now())
                       OR (status = 'RUNNING' AND locked_until < now())
                    ORDER BY priority, demand DESC, run_after, id
                    FOR UPDATE SKIP LOCKED
                    LIMIT 1)
                RETURNING id, type, subject_id, attempts
                """)
                .param("worker", workerId)
                .param("lockSeconds", (double) lockDuration.toSeconds())
                .query((rs, i) -> new ClaimedJob(
                        rs.getLong("id"), rs.getString("type"), rs.getLong("subject_id"), rs.getInt("attempts")))
                .optional();
    }

    @Transactional
    public void complete(long jobId) {
        jdbc.sql("UPDATE sync_job SET status = 'DONE', locked_by = NULL, locked_until = NULL, "
                        + "last_error = NULL, updated_at = now() WHERE id = :id")
                .param("id", jobId)
                .update();
    }

    /**
     * Falla con reintento: vuelve a PENDING con espera exponencial, o queda FAILED si se agotaron los intentos.
     *
     * @return true si se va a reintentar
     */
    @Transactional
    public boolean fail(ClaimedJob job, String error, RetryPolicy retry) {
        if (job.attempts() >= retry.maxAttempts()) {
            failPermanently(job.id(), error);
            return false;
        }
        long delay = Math.min(BACKOFF_BASE_SECONDS * (1L << Math.min(job.attempts() - 1, 20)), retry.maxDelay().toSeconds());
        jdbc.sql("""
                UPDATE sync_job SET status = 'PENDING', locked_by = NULL, locked_until = NULL,
                    run_after = now() + make_interval(secs => :delay), last_error = :error, updated_at = now()
                WHERE id = :id
                """)
                .param("delay", (double) delay)
                .param("error", error)
                .param("id", job.id())
                .update();
        return true;
    }

    @Transactional
    public void failPermanently(long jobId, String error) {
        jdbc.sql("UPDATE sync_job SET status = 'FAILED', locked_by = NULL, locked_until = NULL, "
                        + "last_error = :error, updated_at = now() WHERE id = :id")
                .param("error", error)
                .param("id", jobId)
                .update();
    }

    /** Devuelve el trabajo a la cola sin contarlo como intento (por ejemplo, por falta de cupo en el proveedor). */
    @Transactional
    public void reschedule(ClaimedJob job, Duration delay) {
        jdbc.sql("""
                UPDATE sync_job SET status = 'PENDING', locked_by = NULL, locked_until = NULL,
                    attempts = GREATEST(attempts - 1, 0),
                    run_after = now() + make_interval(secs => :delay), updated_at = now()
                WHERE id = :id
                """)
                .param("delay", (double) delay.toSeconds())
                .param("id", job.id())
                .update();
    }
}
