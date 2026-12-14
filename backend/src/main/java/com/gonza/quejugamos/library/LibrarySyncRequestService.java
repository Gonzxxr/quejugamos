package com.gonza.quejugamos.library;

import com.gonza.quejugamos.auth.AuthProperties;
import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.identity.LinkedAccount;
import com.gonza.quejugamos.identity.LinkedAccountRepository;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.ingestion.SyncJobQueue;
import com.gonza.quejugamos.ingestion.SyncJobType;
import java.time.Clock;
import java.time.Instant;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * Atiende el pedido de un usuario de refrescar su biblioteca. No llama a Steam: solo encola, y lo hace el
 * worker. El enfriamiento evita que un usuario gaste el cupo de Steam de todos apretando el boton.
 */
@Service
@Profile("web")
public class LibrarySyncRequestService {

    private final LinkedAccountRepository accounts;
    private final SyncJobQueue queue;
    private final AuthProperties properties;
    private final Clock clock;

    public LibrarySyncRequestService(
            LinkedAccountRepository accounts, SyncJobQueue queue, AuthProperties properties, Clock clock) {
        this.accounts = accounts;
        this.queue = queue;
        this.properties = properties;
        this.clock = clock;
    }

    public SyncRequestResult request(long userId) {
        LinkedAccount account = accounts.findFirstByUserIdAndProvider(userId, Provider.STEAM)
                .orElseThrow(() -> new NotFoundException("Cuenta de Steam del usuario", userId));

        Instant last = account.getLastSyncedAt();
        if (last != null) {
            Instant next = last.plus(properties.syncCooldown());
            if (next.isAfter(clock.instant())) {
                return new SyncRequestResult(SyncRequestResult.Status.COOLDOWN, next);
            }
        }
        boolean created = queue.enqueue(SyncJobType.LIBRARY_SYNC, account.getId(), SyncJobQueue.PRIORITY_INTERACTIVE);
        return new SyncRequestResult(
                created ? SyncRequestResult.Status.QUEUED : SyncRequestResult.Status.ALREADY_QUEUED, null);
    }
}
