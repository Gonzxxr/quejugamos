package com.gonza.quejugamos.ingestion;

import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.identity.LinkedAccount;
import com.gonza.quejugamos.identity.LinkedAccountRepository;
import com.gonza.quejugamos.identity.ProfileSource;
import com.gonza.quejugamos.identity.ProfileUpdater;
import java.util.List;
import org.springframework.stereotype.Component;

/** Nombre y avatar de una cuenta. Va aparte de la biblioteca para no gastar el cupo de quien la espera (D-48). */
@Component
public class ProfileSyncHandler implements SyncJobHandler {

    private final LinkedAccountRepository accounts;
    private final ProviderRateLimiter rateLimiter;
    private final List<ProfileSource> sources;
    private final ProfileUpdater updater;

    public ProfileSyncHandler(LinkedAccountRepository accounts, ProviderRateLimiter rateLimiter,
            List<ProfileSource> sources, ProfileUpdater updater) {
        this.accounts = accounts;
        this.rateLimiter = rateLimiter;
        this.sources = sources;
        this.updater = updater;
    }

    @Override
    public SyncJobType type() {
        return SyncJobType.PROFILE_SYNC;
    }

    @Override
    public void handle(ClaimedJob job) {
        LinkedAccount account = accounts.findById(job.subjectId())
                .orElseThrow(() -> new NotFoundException("Cuenta vinculada", job.subjectId()));
        for (ProfileSource source : sources) {
            if (source.provider() == account.getProvider()) {
                ProviderRateLimiter.acquireOrRetry(rateLimiter, account.getProvider().name());
                source.fetch(account.getExternalId()).ifPresent(profile -> updater.apply(account.getId(), profile));
            }
        }
    }
}
