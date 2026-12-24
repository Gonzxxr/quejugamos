package com.gonza.quejugamos.ingestion;

import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.identity.FriendsSource;
import com.gonza.quejugamos.identity.FriendsUpdater;
import com.gonza.quejugamos.identity.LinkedAccount;
import com.gonza.quejugamos.identity.LinkedAccountRepository;
import java.util.List;
import org.springframework.stereotype.Component;

/** Amigos de una cuenta, para "Gente para invitar" (D-27). Aparte de la biblioteca, como el perfil (D-48). */
@Component
public class FriendsSyncHandler implements SyncJobHandler {

    private final LinkedAccountRepository accounts;
    private final ProviderRateLimiter rateLimiter;
    private final List<FriendsSource> sources;
    private final FriendsUpdater updater;

    public FriendsSyncHandler(LinkedAccountRepository accounts, ProviderRateLimiter rateLimiter,
            List<FriendsSource> sources, FriendsUpdater updater) {
        this.accounts = accounts;
        this.rateLimiter = rateLimiter;
        this.sources = sources;
        this.updater = updater;
    }

    @Override
    public SyncJobType type() {
        return SyncJobType.FRIENDS_SYNC;
    }

    @Override
    public void handle(ClaimedJob job) {
        LinkedAccount account = accounts.findById(job.subjectId())
                .orElseThrow(() -> new NotFoundException("Cuenta vinculada", job.subjectId()));
        for (FriendsSource source : sources) {
            if (source.provider() == account.getProvider()) {
                ProviderRateLimiter.acquireOrRetry(rateLimiter, account.getProvider().name());
                updater.apply(account.getId(), source.fetch(account.getExternalId()));
            }
        }
    }
}
