package com.gonza.quejugamos.library;

import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.identity.LinkedAccount;
import com.gonza.quejugamos.identity.LinkedAccountRepository;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.ingestion.SyncJobQueue;
import com.gonza.quejugamos.ingestion.SyncJobType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Atiende el pedido de un usuario de refrescar su biblioteca. No llama a Steam: solo encola, y lo hace el
 * worker. El enfriamiento evita que un usuario gaste el cupo de Steam de todos apretando el boton. Se cuenta
 * desde la ultima sincronizacion con datos; un intento que encontro el perfil privado solo pide una espera corta.
 */
@Service
@Profile("web")
public class LibrarySyncRequestService {

    private final LinkedAccountRepository accounts;
    private final SyncJobQueue queue;
    private final LibraryProperties properties;
    private final Clock clock;
    private final JdbcClient jdbc;

    public LibrarySyncRequestService(
            LinkedAccountRepository accounts, SyncJobQueue queue, LibraryProperties properties, Clock clock,
            JdbcClient jdbc) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.queue = queue;
        this.properties = properties;
        this.clock = clock;
    }

    public SyncRequestResult request(long userId) {
        LinkedAccount account = accounts.findFirstByUserIdAndProvider(userId, Provider.STEAM)
                .orElseThrow(() -> new NotFoundException("Cuenta de Steam del usuario", userId));

        Instant next = latest(
                plus(account.getLastSyncedAt(), properties.syncCooldown()),
                plus(account.getLastAttemptedAt(), properties.privateRetryCooldown()));
        if (next != null && next.isAfter(clock.instant())) {
            return new SyncRequestResult(SyncRequestResult.Status.COOLDOWN, next);
        }
        boolean created = queue.enqueue(SyncJobType.LIBRARY_SYNC, account.getId(), SyncJobQueue.PRIORITY_INTERACTIVE);
        return new SyncRequestResult(
                created ? SyncRequestResult.Status.QUEUED : SyncRequestResult.Status.ALREADY_QUEUED, null);
    }

    /** Como viene la biblioteca que alguien espera. El orden es aproximado: sin cupo, un trabajo vuelve a la cola. */
    public LibrarySyncProgress progress(long userId) {
        return jdbc.sql("""
                SELECT j.status, (
                    SELECT count(*) FROM sync_job o
                    WHERE o.type = 'LIBRARY_SYNC' AND o.status IN ('PENDING', 'RUNNING')
                      AND (o.priority, o.created_at, o.id) < (j.priority, j.created_at, j.id)) AS ahead
                FROM sync_job j JOIN linked_account a ON a.id = j.subject_id
                WHERE j.type = 'LIBRARY_SYNC' AND a.user_id = :u
                ORDER BY j.id DESC LIMIT 1
                """)
                .param("u", userId)
                .query((rs, i) -> switch (rs.getString("status")) {
                    case "PENDING" -> new LibrarySyncProgress(LibrarySyncProgress.State.QUEUED, rs.getInt("ahead"));
                    case "RUNNING" -> new LibrarySyncProgress(LibrarySyncProgress.State.RUNNING, 0);
                    case "FAILED" -> new LibrarySyncProgress(LibrarySyncProgress.State.FAILED, 0);
                    default -> new LibrarySyncProgress(LibrarySyncProgress.State.IDLE, 0);
                })
                .optional().orElse(new LibrarySyncProgress(LibrarySyncProgress.State.IDLE, 0));
    }

    private static Instant plus(Instant at, Duration wait) {
        return at == null ? null : at.plus(wait);
    }

    private static Instant latest(Instant a, Instant b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.isAfter(b) ? a : b;
    }
}
