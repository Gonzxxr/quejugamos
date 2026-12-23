package com.gonza.quejugamos.alerting;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Busca lo que anda mal. Los textos salen a un servicio externo: nunca llevan datos de usuarios. */
@Component
public class ProblemFinder {

    private static final int MAX_ERROR_CHARS = 160;

    private final JdbcClient jdbc;
    private final AlertProperties properties;
    private final Clock clock;

    public ProblemFinder(JdbcClient jdbc, AlertProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    public List<Problem> find() {
        List<Problem> problems = new ArrayList<>(failedJobs());
        problems.addAll(stuckLibraries());
        problems.addAll(lateBackup());
        return problems;
    }

    /**
     * Por cada trabajo cuenta solo como termino la ultima vez: si despues de fallar salio bien, ya no es un
     * problema; si esta otra vez en la cola, lo sigue siendo hasta que salga bien.
     */
    private List<Problem> failedJobs() {
        return jdbc.sql("""
                SELECT type, count(*) AS total, (array_agg(last_error ORDER BY updated_at DESC))[1] AS error
                FROM (SELECT DISTINCT ON (type, subject_id) type, status, last_error, updated_at
                      FROM sync_job WHERE status IN ('DONE', 'FAILED')
                      ORDER BY type, subject_id, updated_at DESC, id DESC) last
                WHERE status = 'FAILED'
                GROUP BY type ORDER BY type
                """)
                .query((rs, i) -> new Problem("trabajos:" + rs.getString("type"),
                        "Trabajos fallidos: " + rs.getString("type"),
                        rs.getInt("total") + " sin resolver. Ultimo error: " + clean(rs.getString("error"))))
                .list();
    }

    /** Alguien mirando una pantalla vacia: pidio sincronizar, o recien entro y nunca tuvo biblioteca. */
    private List<Problem> stuckLibraries() {
        int waiting = jdbc.sql("""
                SELECT count(*) FROM sync_job j JOIN linked_account a ON a.id = j.subject_id
                WHERE j.type = 'LIBRARY_SYNC' AND j.status IN ('PENDING', 'RUNNING')
                  AND j.created_at < now() - make_interval(secs => :wait)
                  AND (j.priority = 1 OR a.last_synced_at IS NULL)
                """)
                .param("wait", (double) properties.libraryWait().toSeconds())
                .query(Integer.class).single();
        return waiting == 0 ? List.of() : List.of(new Problem("bibliotecas", "Bibliotecas demoradas",
                waiting + " esperando hace mas de " + properties.libraryWait().toMinutes() + " minutos"));
    }

    private List<Problem> lateBackup() {
        if (properties.backupMarker().isBlank()) {
            return List.of();
        }
        try {
            Instant last = Files.getLastModifiedTime(Path.of(properties.backupMarker())).toInstant();
            Duration age = Duration.between(last, clock.instant());
            return age.compareTo(properties.backupMaxAge()) <= 0 ? List.of()
                    : List.of(backupProblem("El ultimo que llego a Drive es de hace " + age.toHours() + " horas"));
        } catch (IOException e) {
            return List.of(backupProblem("No se encontro la marca del ultimo backup"));
        }
    }

    private static Problem backupProblem(String detail) {
        return new Problem("backup", "Backup atrasado", detail);
    }

    /** Sin direcciones (pueden llevar claves) ni numeros largos (Steam IDs). */
    static String clean(String error) {
        if (error == null) {
            return "sin detalle";
        }
        String text = error.replaceAll("(?i)https?://\\S+", "[direccion]").replaceAll("\\d{8,}", "[numero]").strip();
        return text.length() <= MAX_ERROR_CHARS ? text : text.substring(0, MAX_ERROR_CHARS) + "...";
    }
}
