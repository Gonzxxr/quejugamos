package com.gonza.quejugamos.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gonza.quejugamos.catalog.CatalogEntry;
import com.gonza.quejugamos.catalog.GameModes;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.ingestion.steam.SteamLibrarySource;
import com.gonza.quejugamos.ingestion.steam.SteamStoreCatalogSource;
import com.gonza.quejugamos.library.LibraryFetchResult;
import com.gonza.quejugamos.library.OwnedGame;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@ActiveProfiles("worker")
class CatalogEnrichWorkerTest extends IntegrationTestBase {

    @Autowired
    SyncWorker worker;

    @Autowired
    SyncJobQueue queue;

    @Autowired
    CatalogSweeper sweeper;

    @MockitoBean
    SteamStoreCatalogSource store;

    @MockitoBean
    SteamLibrarySource library;

    @MockitoBean
    com.gonza.quejugamos.ingestion.steam.SteamProfileSource profiles;

    @MockitoBean
    com.gonza.quejugamos.ingestion.steam.SteamFriendsSource friends;

    @MockitoBean
    ProviderRateLimiter rateLimiter;

    /** Los trabajos de tags llaman a SteamSpy: en los tests nunca se toca el sitio real. */
    @MockitoBean
    com.gonza.quejugamos.ingestion.steamspy.SteamSpySource steamSpy;

    @BeforeEach
    void setUp() {
        when(store.provider()).thenReturn(Provider.STEAM);
        when(library.provider()).thenReturn(Provider.STEAM);
        when(rateLimiter.tryAcquire(anyString())).thenReturn(true);
        when(steamSpy.details(anyString())).thenReturn(Optional.empty());
    }

    private long steamGame(String name, String appId) {
        long id = jdbc.queryForObject("INSERT INTO game (name) VALUES (?) RETURNING id", Long.class, name);
        jdbc.update("INSERT INTO game_external_id (game_id, provider, external_id) VALUES (?, 'STEAM', ?)", id, appId);
        return id;
    }

    private static CatalogEntry entry(String appId, String name) {
        return new CatalogEntry(appId, name, "GAME", false, false, null, "corta", "larga", null, null, List.of("Action"),
                new GameModes(true, false, false, false, false, false, false, false), null);
    }

    private String jobStatus() {
        return jdbc.queryForObject("SELECT status FROM sync_job", String.class);
    }

    private String gameStatus(long id) {
        return jdbc.queryForObject("SELECT enrichment_status FROM game WHERE id = ?", String.class, id);
    }

    @Test
    void enrichesAGameAndFinishesTheJob() {
        long id = steamGame("viejo", "730");
        when(store.fetch("730")).thenReturn(Optional.of(entry("730", "Counter-Strike 2")));
        queue.enqueue(SyncJobType.CATALOG_ENRICH, id, 3);

        assertThat(worker.processOne()).isTrue();

        assertThat(jobStatus()).isEqualTo("DONE");
        assertThat(gameStatus(id)).isEqualTo("ENRICHED");
        assertThat(jdbc.queryForObject("SELECT name FROM game WHERE id = ?", String.class, id)).isEqualTo("Counter-Strike 2");
        verify(rateLimiter).tryAcquire("STEAMSTORE");
    }

    @Test
    void aGameSteamDoesNotHaveIsMarkedUnavailableAndTheJobIsDone() {
        long id = steamGame("retirado", "111");
        when(store.fetch("111")).thenReturn(Optional.empty());
        queue.enqueue(SyncJobType.CATALOG_ENRICH, id, 3);

        worker.processOne();

        assertThat(jobStatus()).isEqualTo("DONE");
        assertThat(gameStatus(id)).isEqualTo("UNAVAILABLE");
    }

    @Test
    void withoutQuotaTheStoreIsNotCalledAndTheJobWaits() {
        long id = steamGame("g", "730");
        when(rateLimiter.tryAcquire("STEAMSTORE")).thenReturn(false);
        queue.enqueue(SyncJobType.CATALOG_ENRICH, id, 3);

        worker.processOne();

        verify(store, never()).fetch(anyString());
        assertThat(jobStatus()).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT attempts FROM sync_job", Integer.class)).isZero();
        assertThat(gameStatus(id)).isEqualTo("PENDING");
    }

    @Test
    void aTemporaryFailureIsRetriedLaterAndTheGameStaysPending() {
        long id = steamGame("g", "730");
        when(store.fetch("730")).thenThrow(new ExternalApiException("La tienda de Steam respondio HTTP 429", true));
        queue.enqueue(SyncJobType.CATALOG_ENRICH, id, 3);

        worker.processOne();

        assertThat(jobStatus()).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT last_error FROM sync_job", String.class)).contains("429");
        assertThat(gameStatus(id)).isEqualTo("PENDING");
    }

    @Test
    void aPermanentFailureFailsTheJob() {
        long id = steamGame("g", "730");
        when(store.fetch("730")).thenThrow(new ExternalApiException("HTTP 400", false));
        queue.enqueue(SyncJobType.CATALOG_ENRICH, id, 3);

        worker.processOne();

        assertThat(jobStatus()).isEqualTo("FAILED");
    }

    @Test
    void aGameWithoutASteamIdFailsWithoutCallingTheStore() {
        long id = jdbc.queryForObject("INSERT INTO game (name) VALUES ('huerfano') RETURNING id", Long.class);
        queue.enqueue(SyncJobType.CATALOG_ENRICH, id, 3);

        worker.processOne();

        assertThat(jobStatus()).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT last_error FROM sync_job", String.class)).contains("no tiene id de Steam");
        verify(store, never()).fetch(anyString());
    }

    @Test
    void theSweeperQueuesGamesThatNeverGotAFicha() {
        long a = steamGame("a", "1");
        long b = steamGame("b", "2");
        jdbc.update("UPDATE game SET enrichment_status = 'ENRICHED', enriched_at = now() WHERE id = ?", b);

        sweeper.sweep();

        assertThat(jdbc.queryForList("SELECT subject_id FROM sync_job WHERE type = 'CATALOG_ENRICH'", Long.class))
                .containsExactly(a);
        assertThat(jdbc.queryForObject("SELECT DISTINCT priority FROM sync_job", Integer.class)).isEqualTo(6);
    }

    @Test
    void aLibrarySyncLeadsToEveryNewGameGettingItsFicha() {
        long user = createUser("gonza");
        long account = createSteamAccount(user, "76561198000000438");
        when(library.fetch("76561198000000438")).thenReturn(LibraryFetchResult.publicProfile(List.of(
                new OwnedGame("730", "CS2", 600, 0, null), new OwnedGame("570", "Dota 2", 30, 0, null))));
        when(store.fetch("730")).thenReturn(Optional.of(entry("730", "Counter-Strike 2")));
        when(store.fetch("570")).thenReturn(Optional.empty());
        queue.enqueue(SyncJobType.LIBRARY_SYNC, account, 1);

        // La biblioteca primero (prioridad 1), despues perfil y amigos (2), y fichas y tags de los dos juegos (prioridad 3).
        int processed = 0;
        while (worker.processOne()) {
            processed++;
        }

        assertThat(processed).isEqualTo(1 + 2 + 2 + 2);
        assertThat(jdbc.queryForList("SELECT enrichment_status FROM game ORDER BY id", String.class))
                .containsExactly("ENRICHED", "UNAVAILABLE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sync_job WHERE status = 'DONE'", Integer.class)).isEqualTo(7);
        assertThat(jdbc.queryForObject("SELECT name FROM game WHERE id = (SELECT game_id FROM game_external_id WHERE external_id = '730')",
                String.class)).isEqualTo("Counter-Strike 2");
    }
}
