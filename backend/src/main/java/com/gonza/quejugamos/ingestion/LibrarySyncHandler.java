package com.gonza.quejugamos.ingestion;

import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.identity.FriendsSource;
import com.gonza.quejugamos.identity.FriendsUpdater;
import com.gonza.quejugamos.identity.LinkedAccount;
import com.gonza.quejugamos.identity.LinkedAccountRepository;
import com.gonza.quejugamos.identity.ProfileSource;
import com.gonza.quejugamos.identity.ProfileUpdater;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.library.LibraryFetchResult;
import com.gonza.quejugamos.library.LibrarySource;
import com.gonza.quejugamos.library.LibrarySyncService;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class LibrarySyncHandler implements SyncJobHandler {

    /** Espera antes de reintentar cuando no hubo cupo. */
    static final Duration NO_QUOTA_DELAY = Duration.ofSeconds(2);
    private static final Logger log = LoggerFactory.getLogger(LibrarySyncHandler.class);

    private final LinkedAccountRepository accounts;
    private final ProviderRateLimiter rateLimiter;
    private final LibrarySyncService syncService;
    private final List<LibrarySource> sources;
    private final List<ProfileSource> profiles;
    private final ProfileUpdater profileUpdater;
    private final List<FriendsSource> friends;
    private final FriendsUpdater friendsUpdater;

    public LibrarySyncHandler(
            LinkedAccountRepository accounts,
            ProviderRateLimiter rateLimiter,
            LibrarySyncService syncService,
            List<LibrarySource> sources,
            List<ProfileSource> profiles,
            ProfileUpdater profileUpdater,
            List<FriendsSource> friends,
            FriendsUpdater friendsUpdater) {
        this.accounts = accounts;
        this.rateLimiter = rateLimiter;
        this.syncService = syncService;
        this.sources = sources;
        this.profiles = profiles;
        this.profileUpdater = profileUpdater;
        this.friends = friends;
        this.friendsUpdater = friendsUpdater;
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
        refreshProfile(account);
        refreshFriends(account);
    }

    /** Amigos, para "Gente para invitar" (D-27): otro extra, con las mismas reglas que el perfil. */
    private void refreshFriends(LinkedAccount account) {
        Optional<FriendsSource> source = friends.stream()
                .filter(f -> f.provider() == account.getProvider())
                .findFirst();
        if (source.isEmpty() || !rateLimiter.tryAcquire(account.getProvider().name())) {
            return;
        }
        try {
            friendsUpdater.apply(account.getId(), source.get().fetch(account.getExternalId()));
        } catch (ExternalApiException e) {
            log.warn("No se pudieron traer los amigos de la cuenta {}: {}", account.getId(), e.getMessage());
        }
    }

    /**
     * Nombre y avatar: es un extra. Si falla o no hay cupo, la biblioteca ya quedo sincronizada y el perfil se
     * actualiza en el proximo sync.
     */
    private void refreshProfile(LinkedAccount account) {
        Optional<ProfileSource> profileSource = profiles.stream()
                .filter(p -> p.provider() == account.getProvider())
                .findFirst();
        if (profileSource.isEmpty() || !rateLimiter.tryAcquire(account.getProvider().name())) {
            return;
        }
        try {
            profileSource.get().fetch(account.getExternalId())
                    .ifPresent(profile -> profileUpdater.apply(account.getId(), profile));
        } catch (ExternalApiException e) {
            log.warn("No se pudo actualizar el perfil de la cuenta {}: {}", account.getId(), e.getMessage());
        }
    }
}
