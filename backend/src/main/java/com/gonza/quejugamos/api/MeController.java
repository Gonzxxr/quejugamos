package com.gonza.quejugamos.api;

import com.gonza.quejugamos.account.AccountDeletionService;
import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.identity.AppUser;
import com.gonza.quejugamos.identity.AppUserRepository;
import com.gonza.quejugamos.identity.LinkedAccountRepository;
import com.gonza.quejugamos.library.LibraryItem;
import com.gonza.quejugamos.library.LibraryQueryService;
import com.gonza.quejugamos.library.LibrarySyncProgress;
import com.gonza.quejugamos.library.LibrarySyncRequestService;
import com.gonza.quejugamos.library.SyncRequestResult;
import com.gonza.quejugamos.metrics.AdminAccess;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints del usuario autenticado. El id sale del token, nunca de un parametro del pedido. */
@RestController
@Profile("web")
@RequestMapping("/api/v1/me")
public class MeController {

    private final AppUserRepository users;
    private final LinkedAccountRepository linkedAccounts;
    private final LibraryQueryService library;
    private final LibrarySyncRequestService syncRequests;
    private final Clock clock;

    private final AdminAccess admin;
    private final AccountDeletionService deletion;

    public MeController(
            AppUserRepository users,
            LinkedAccountRepository linkedAccounts,
            LibraryQueryService library,
            LibrarySyncRequestService syncRequests,
            Clock clock,
            AdminAccess admin,
            AccountDeletionService deletion) {
        this.deletion = deletion;
        this.admin = admin;
        this.users = users;
        this.linkedAccounts = linkedAccounts;
        this.library = library;
        this.syncRequests = syncRequests;
        this.clock = clock;
    }

    @GetMapping
    public MeResponse me(@AuthenticationPrincipal Jwt jwt) {
        long userId = userId(jwt);
        AppUser user = users.findById(userId).orElseThrow(() -> new NotFoundException("Usuario", userId));
        List<AccountInfo> accounts = linkedAccounts.findByUserId(userId).stream()
                .map(a -> new AccountInfo(
                        a.getProvider().name(),
                        a.getExternalId(),
                        a.getProfileVisibility().name(),
                        a.getSyncStatus().name(),
                        a.getLastSyncedAt()))
                .toList();
        return new MeResponse(user.getId(), user.getDisplayName(), user.getAvatarUrl(), accounts, admin.isAdmin(userId));
    }

    /** Borra la cuenta y todo lo suyo, sin vuelta atras (D-46). Desde ahi sus tokens dejan de valer. */
    @DeleteMapping
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt) {
        deletion.delete(userId(jwt));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/library")
    public List<LibraryItem> library(@AuthenticationPrincipal Jwt jwt) {
        return library.forUser(userId(jwt));
    }

    /** Como viene: la app lo consulta mientras alguien espera su primera biblioteca (D-48). */
    @GetMapping("/library/sync")
    public LibrarySyncProgress syncProgress(@AuthenticationPrincipal Jwt jwt) {
        return syncRequests.progress(userId(jwt));
    }

    @PostMapping("/library/sync")
    public ResponseEntity<SyncResponse> sync(@AuthenticationPrincipal Jwt jwt) {
        SyncRequestResult result = syncRequests.request(userId(jwt));
        if (result.status() == SyncRequestResult.Status.COOLDOWN) {
            long retryAfter = Math.max(1, Duration.between(clock.instant(), result.nextSyncAt()).toSeconds());
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfter))
                    .body(new SyncResponse(result.status().name(), result.nextSyncAt()));
        }
        return ResponseEntity.accepted().body(new SyncResponse(result.status().name(), null));
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }

    /** @param admin si puede ver las metricas (ADMIN_STEAM_IDS) */
    public record MeResponse(long id, String displayName, String avatarUrl, List<AccountInfo> accounts, boolean admin) {
    }

    public record AccountInfo(
            String provider, String externalId, String profileVisibility, String syncStatus, Instant lastSyncedAt) {
    }

    public record SyncResponse(String status, Instant nextSyncAt) {
    }
}
