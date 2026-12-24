package com.gonza.quejugamos.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.identity.PlayerProfile;
import com.gonza.quejugamos.ingestion.steam.SteamFriendsSource;
import com.gonza.quejugamos.ingestion.steam.SteamLibrarySource;
import com.gonza.quejugamos.ingestion.steam.SteamProfileSource;
import com.gonza.quejugamos.library.LibraryFetchResult;
import com.gonza.quejugamos.library.OwnedGame;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@ActiveProfiles("worker")
class SyncWorkerTest extends IntegrationTestBase {

    @Autowired
    SyncWorker worker;

    @Autowired
    SyncJobQueue queue;

    @MockitoBean
    SteamLibrarySource steam;

    @MockitoBean
    SteamProfileSource profiles;

    @MockitoBean
    SteamFriendsSource friends;

    @MockitoBean
    ProviderRateLimiter rateLimiter;

    long accountId;

    @BeforeEach
    void setUp() {
        when(steam.provider()).thenReturn(Provider.STEAM);
        when(profiles.provider()).thenReturn(Provider.STEAM);
        when(friends.provider()).thenReturn(Provider.STEAM);
        when(friends.fetch(anyString())).thenReturn(java.util.Optional.of(List.of()));
        when(rateLimiter.tryAcquire(anyString())).thenReturn(true);
        accountId = createSteamAccount(createUser("gonza"), "76561198000000001");
    }

    @Test
    void returnsFalseWhenThereIsNothingToDo() {
        assertThat(worker.processOne()).isFalse();
    }

    @Test
    void syncsALibraryEndToEndAndMarksTheJobDone() {
        when(steam.fetch("76561198000000001")).thenReturn(
                LibraryFetchResult.publicProfile(List.of(new OwnedGame("730", "CS2", 600, 0, null))));
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 1);

        assertThat(worker.processOne()).isTrue();

        assertThat(jobStatus()).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT playtime_minutes FROM library_entry", Integer.class)).isEqualTo(600);
        assertThat(jdbc.queryForObject("SELECT sync_status FROM linked_account", String.class)).isEqualTo("OK");
    }

    private List<String> storedFriends() {
        return jdbc.queryForList("SELECT friend_external_id FROM account_friend ORDER BY 1", String.class);
    }

    private Boolean friendsPrivate() {
        return jdbc.queryForObject("SELECT friends_private FROM linked_account WHERE id = ?", Boolean.class, accountId);
    }

    @Test
    void theSyncAlsoBringsTheSteamFriendsReplacingTheOldOnes() {
        when(steam.fetch(anyString())).thenReturn(LibraryFetchResult.publicProfile(List.of()));
        when(friends.fetch("76561198000000001")).thenReturn(java.util.Optional.of(List.of("76561198000000002", "76561198000000003")));
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 1);
        syncWithExtras();
        assertThat(storedFriends()).containsExactly("76561198000000002", "76561198000000003");
        assertThat(friendsPrivate()).isFalse();

        when(friends.fetch("76561198000000001")).thenReturn(java.util.Optional.of(List.of("76561198000000004")));
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 1);
        syncWithExtras();

        assertThat(storedFriends()).containsExactly("76561198000000004");
    }

    @Test
    void aPrivateFriendsListKeepsWhatWeHadAndIsMarked() {
        when(steam.fetch(anyString())).thenReturn(LibraryFetchResult.publicProfile(List.of()));
        when(friends.fetch(anyString())).thenReturn(java.util.Optional.of(List.of("76561198000000002")));
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 1);
        syncWithExtras();

        when(friends.fetch(anyString())).thenReturn(java.util.Optional.empty());
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 1);
        syncWithExtras();

        assertThat(storedFriends()).containsExactly("76561198000000002");
        assertThat(friendsPrivate()).isTrue();
    }

    @Test
    void ifTheFriendsFailTheLibraryIsStillSynced() {
        when(steam.fetch(anyString())).thenReturn(
                LibraryFetchResult.publicProfile(List.of(new OwnedGame("730", "CS2", 600, 0, null))));
        when(friends.fetch(anyString())).thenThrow(new ExternalApiException("Steam respondio HTTP 503", true));
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 1);

        syncWithExtras();

        assertThat(jobStatus()).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT playtime_minutes FROM library_entry", Integer.class)).isEqualTo(600);
        assertThat(friendsPrivate()).isNull();
    }

    @Test
    void theSyncAlsoBringsTheSteamNameAndAvatar() {
        when(steam.fetch("76561198000000001")).thenReturn(LibraryFetchResult.publicProfile(List.of()));
        when(profiles.fetch("76561198000000001")).thenReturn(java.util.Optional.of(
                new PlayerProfile("Gonzxxr", "https://avatars.steamstatic.com/abc_full.jpg")));
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 1);

        syncWithExtras();

        assertThat(jdbc.queryForObject("SELECT display_name || ' ' || avatar_url FROM app_user", String.class))
                .isEqualTo("Gonzxxr https://avatars.steamstatic.com/abc_full.jpg");
    }

    @Test
    void ifTheProfileFailsTheLibraryIsStillSynced() {
        when(steam.fetch("76561198000000001")).thenReturn(
                LibraryFetchResult.publicProfile(List.of(new OwnedGame("730", "CS2", 600, 0, null))));
        when(profiles.fetch(anyString())).thenThrow(new ExternalApiException("Steam respondio HTTP 503", true));
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 1);

        syncWithExtras();

        assertThat(jobStatus()).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM library_entry", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT display_name FROM app_user", String.class)).isEqualTo("gonza");
    }

    /** Biblioteca, perfil y amigos: salen en ese orden, antes que las fichas del catalogo. */
    private void syncWithExtras() {
        for (int i = 0; i < 3; i++) {
            worker.processOne();
        }
    }

    @Test
    void withoutQuotaForTheProfileTheLibrarySyncsAndTheProfileWaits() {
        when(steam.fetch("76561198000000001")).thenReturn(LibraryFetchResult.publicProfile(List.of()));
        when(rateLimiter.tryAcquire("STEAM")).thenReturn(true, false);
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 1);

        syncWithExtras();

        assertThat(jobStatus()).isEqualTo("DONE");
        verify(profiles, never()).fetch(anyString());
        assertThat(jdbc.queryForObject("SELECT status || attempts FROM sync_job WHERE type = 'PROFILE_SYNC'", String.class))
                .isEqualTo("PENDING0");
    }

    @Test
    void everyWaitingLibraryGoesBeforeAnyProfileOrFriends() {
        when(steam.fetch(anyString())).thenReturn(LibraryFetchResult.publicProfile(List.of()));
        long second = createSteamAccount(createUser("amigo"), "76561198000000002");
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 1);
        queue.enqueue(SyncJobType.LIBRARY_SYNC, second, 1);

        worker.processOne();
        worker.processOne();

        verify(steam).fetch("76561198000000002");
        verify(profiles, never()).fetch(anyString());
        verify(friends, never()).fetch(anyString());
    }


    @Test
    void withoutQuotaTheJobIsRescheduledWithoutCallingSteamOrSpendingAnAttempt() {
        when(rateLimiter.tryAcquire("STEAM")).thenReturn(false);
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 1);

        worker.processOne();

        verify(steam, never()).fetch(anyString());
        assertThat(jobStatus()).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT attempts FROM sync_job", Integer.class)).isZero();
    }

    @Test
    void aRetryableSteamFailureBacksOffAndKeepsTheError() {
        when(steam.fetch(anyString())).thenThrow(new ExternalApiException("Steam respondio HTTP 503", true));
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 1);

        worker.processOne();

        assertThat(jobStatus()).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT last_error FROM sync_job", String.class)).contains("503");
        assertThat(jdbc.queryForObject("SELECT run_after > now() FROM sync_job", Boolean.class)).isTrue();
    }

    @Test
    void aNonRetryableFailureFailsTheJobImmediately() {
        when(steam.fetch(anyString())).thenThrow(new ExternalApiException("Steam respondio HTTP 403", false));
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 1);

        worker.processOne();

        assertThat(jobStatus()).isEqualTo("FAILED");
    }

    @Test
    void anUnexpectedErrorIsRetriedInsteadOfKillingTheWorker() {
        when(steam.fetch(anyString())).thenThrow(new IllegalStateException("inesperado"));
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 1);

        assertThat(worker.processOne()).isTrue();

        assertThat(jobStatus()).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT last_error FROM sync_job", String.class)).contains("inesperado");
    }

    @Test
    void aJobForAnAccountThatNoLongerExistsFailsWithoutRetrying() {
        queue.enqueue(SyncJobType.LIBRARY_SYNC, 99999, 1);

        worker.processOne();

        assertThat(jobStatus()).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT last_error FROM sync_job", String.class)).contains("no encontrado");
    }

    @Test
    void aJobWithAnUnknownTypeFailsPermanently() {
        jdbc.update("INSERT INTO sync_job (type, subject_id) VALUES ('TIPO_QUE_NO_EXISTE', 1)");

        worker.processOne();

        assertThat(jdbc.queryForObject("SELECT status FROM sync_job", String.class)).isEqualTo("FAILED");
    }

    @Test
    void pollProcessesEverythingAvailableInOneTick() {
        when(steam.fetch(anyString())).thenReturn(LibraryFetchResult.publicProfile(List.of()));
        long second = createSteamAccount(createUser("amigo"), "76561198000000002");
        queue.enqueue(SyncJobType.LIBRARY_SYNC, accountId, 5);
        queue.enqueue(SyncJobType.LIBRARY_SYNC, second, 5);

        worker.poll();

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM sync_job WHERE status = 'DONE' AND type = 'LIBRARY_SYNC'", Integer.class)).isEqualTo(2);
    }

    private String jobStatus() {
        // Solo el trabajo de biblioteca: sincronizarla tambien encola las fichas del catalogo.
        return jdbc.queryForObject("SELECT status FROM sync_job WHERE type = 'LIBRARY_SYNC'", String.class);
    }
}
