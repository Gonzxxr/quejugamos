package com.gonza.quejugamos.ingestion;

import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.identity.LinkedAccount;
import com.gonza.quejugamos.identity.LinkedAccountRepository;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.library.LibraryFetchResult;
import com.gonza.quejugamos.library.LibrarySource;
import com.gonza.quejugamos.library.LibrarySyncService;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class LibrarySyncHandler implements SyncJobHandler {

    /** Espera antes de reintentar cuando no hubo cupo. */
    static final Duration NO_QUOTA_DELAY = Duration.ofSeconds(2);

    private final LinkedAccountRepository accounts;
    private final ProviderRateLimiter rateLimiter;
    private final LibrarySyncService syncService;
    private final List<LibrarySource> sources;

    public LibrarySyncHandler(
            LinkedAccountRepository accounts,
            ProviderRateLimiter rateLimiter,
            LibrarySyncService syncService,
            List<LibrarySource> sources) {
        this.accounts = accounts;
        this.rateLimiter = rateLimiter;
        this.syncService = syncService;
        this.sources = sources;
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
        if (!rateLimiter.tryAcquire(account.getProvider().name())) {
            throw new RateLimitedException(account.getProvider().name(), NO_QUOTA_DELAY);
        }
        LibraryFetchResult result = source.fetch(account.getExternalId());
        syncService.apply(account.getId(), result);
    }
}
