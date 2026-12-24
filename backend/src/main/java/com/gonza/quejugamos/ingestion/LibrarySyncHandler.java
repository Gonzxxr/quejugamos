package com.gonza.quejugamos.ingestion;

import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.identity.LinkedAccount;
import com.gonza.quejugamos.identity.LinkedAccountRepository;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.library.LibraryFetchResult;
import com.gonza.quejugamos.library.LibrarySource;
import com.gonza.quejugamos.library.LibrarySyncService;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class LibrarySyncHandler implements SyncJobHandler {

    private final LinkedAccountRepository accounts;
    private final ProviderRateLimiter rateLimiter;
    private final LibrarySyncService syncService;
    private final List<LibrarySource> sources;
    private final SyncJobQueue queue;

    public LibrarySyncHandler(
            LinkedAccountRepository accounts,
            ProviderRateLimiter rateLimiter,
            LibrarySyncService syncService,
            List<LibrarySource> sources,
            SyncJobQueue queue) {
        this.accounts = accounts;
        this.rateLimiter = rateLimiter;
        this.syncService = syncService;
        this.sources = sources;
        this.queue = queue;
    }

    private Optional<LibrarySource> sourceFor(Provider provider) {
        return sources.stream().filter(s -> s.provider() == provider).findFirst();
    }

    @Override
    public SyncJobType type() {
        return SyncJobType.LIBRARY_SYNC;
    }

    @Override
    public void handle(ClaimedJob job) {
        LinkedAccount account = accounts.findById(job.subjectId())
                .orElseThrow(() -> new NotFoundException("Cuenta vinculada", job.subjectId()));
        LibrarySource source = sourceFor(account.getProvider()).orElseThrow(() ->
                new ExternalApiException("No hay fuente de bibliotecas para " + account.getProvider(), false));
        ProviderRateLimiter.acquireOrRetry(rateLimiter, account.getProvider().name());
        LibraryFetchResult result = source.fetch(account.getExternalId());
        syncService.apply(account.getId(), result);
        // Extras: si fallan o tardan, la biblioteca ya esta.
        queue.enqueue(SyncJobType.PROFILE_SYNC, account.getId(), SyncJobQueue.PRIORITY_ACCOUNT_EXTRAS);
        queue.enqueue(SyncJobType.FRIENDS_SYNC, account.getId(), SyncJobQueue.PRIORITY_ACCOUNT_EXTRAS);
    }
}
