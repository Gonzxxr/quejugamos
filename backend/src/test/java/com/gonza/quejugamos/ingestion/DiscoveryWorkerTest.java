package com.gonza.quejugamos.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gonza.quejugamos.catalog.GameTags;
import com.gonza.quejugamos.catalog.ListedGame;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.ingestion.steam.SteamLibrarySource;
import com.gonza.quejugamos.ingestion.steam.SteamStoreCatalogSource;
import com.gonza.quejugamos.ingestion.steam.SteamTopSellersSource;
import com.gonza.quejugamos.ingestion.steamspy.SteamSpySource;
import com.gonza.quejugamos.pricing.DolarApiFxSource;
import com.gonza.quejugamos.pricing.PriceInfo;
import com.gonza.quejugamos.pricing.PriceLookup;
import com.gonza.quejugamos.pricing.PricingJobs;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Carga del catalogo de populares, tags y precios, de punta a punta en el worker (con las APIs simuladas). */
@ActiveProfiles("worker")
class DiscoveryWorkerTest extends IntegrationTestBase {

    @Autowired
    SyncWorker worker;

    @Autowired
    SyncJobQueue queue;

    @Autowired
    CatalogSeedScheduler seedScheduler;

    @Autowired
    PricingJobs pricingJobs;

    @MockitoBean
    SteamSpySource steamSpy;

    @MockitoBean
    SteamTopSellersSource topSellers;

    @MockitoBean
    SteamStoreCatalogSource store;

    @MockitoBean
    SteamLibrarySource library;

    @MockitoBean
    DolarApiFxSource fx;

    @MockitoBean
    ProviderRateLimiter rateLimiter;

    @BeforeEach
    void setUp() {
        when(store.provider()).thenReturn(Provider.STEAM);
        when(store.maxBatch()).thenReturn(2);
        when(library.provider()).thenReturn(Provider.STEAM);
        when(rateLimiter.tryAcquire(anyString())).thenReturn(true);
    }

    private long steamGame(String name, String appId) {
        long id = jdbc.queryForObject("INSERT INTO game (name) VALUES (?) RETURNING id", Long.class, name);
        jdbc.update("INSERT INTO game_external_id (game_id, provider, external_id) VALUES (?, 'STEAM', ?)", id, appId);
        return id;
    }

    @Test
    void theDailySeedQueuesTheConfiguredPages() {
        seedScheduler.seed();
        seedScheduler.seed();

        assertThat(jdbc.queryForList("SELECT subject_id FROM sync_job WHERE type = 'CATALOG_SEED' ORDER BY subject_id", Long.class))
                .containsExactlyElementsOf(java.util.stream.LongStream.range(0, 30).boxed().toList());
    }

    @Test
    void aSeedPageAddsPopularGamesToTheCatalog() {
        when(topSellers.topSellers(0)).thenReturn(List.of(new ListedGame("570", "Dota 2")));
        queue.enqueue(SyncJobType.CATALOG_SEED, 0, 5);

        worker.processOne();

        assertThat(jdbc.queryForObject("SELECT status FROM sync_job", String.class)).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT name FROM game", String.class)).isEqualTo("Dota 2");
        verify(rateLimiter).tryAcquire("STEAMSTORE");
    }

    @Test
    void theSeedSharesTheStoreLimit() {
        when(rateLimiter.tryAcquire("STEAMSTORE")).thenReturn(false);
        queue.enqueue(SyncJobType.CATALOG_SEED, 0, 5);

        worker.processOne();

        verify(topSellers, never()).topSellers(org.mockito.ArgumentMatchers.anyInt());
        assertThat(jdbc.queryForObject("SELECT status FROM sync_job", String.class)).isEqualTo("PENDING");
    }

    /** La fuente se puede caer por horas (paso con SteamSpy el 22 dic 2026): con los 5 intentos de siempre, la pagina se perdia en 8 minutos. */
    @Test
    void aSeedPageKeepsRetryingForHoursWhenTheListingIsDown() {
        when(topSellers.topSellers(2)).thenThrow(new ExternalApiException("El listado de Steam respondio HTTP 500", true));
        queue.enqueue(SyncJobType.CATALOG_SEED, 2, 5);
        jdbc.update("UPDATE sync_job SET attempts = 20");

        worker.processOne();

        assertThat(jdbc.queryForObject("SELECT status FROM sync_job", String.class)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject(
                "SELECT run_after BETWEEN now() + interval '25 minutes' AND now() + interval '31 minutes' FROM sync_job",
                Boolean.class)).isTrue();
    }

    @Test
    void aSeedPageGivesUpInTheEnd() {
        when(topSellers.topSellers(2)).thenThrow(new ExternalApiException("El listado de Steam respondio HTTP 500", true));
        queue.enqueue(SyncJobType.CATALOG_SEED, 2, 5);
        jdbc.update("UPDATE sync_job SET attempts = ?", CatalogSeedHandler.RETRY.maxAttempts() - 1);

        worker.processOne();

        assertThat(jdbc.queryForObject("SELECT status FROM sync_job", String.class)).isEqualTo("FAILED");
    }

    @Test
    void theOtherJobsKeepTheUsualAttempts() {
        long id = steamGame("VS", "1794680");
        when(steamSpy.details("1794680")).thenThrow(new ExternalApiException("SteamSpy respondio HTTP 500", true));
        queue.enqueue(SyncJobType.GAME_TAGS, id, 3);
        jdbc.update("UPDATE sync_job SET attempts = 4");

        worker.processOne();

        assertThat(jdbc.queryForObject("SELECT status FROM sync_job", String.class)).isEqualTo("FAILED");
    }

    @Test
    void tagsJobStoresTagsFromSteamSpy() {
        long id = steamGame("VS", "1794680");
        when(steamSpy.details("1794680")).thenReturn(Optional.of(new GameTags(Map.of("Roguelike", 1224), 250_000, 4_000, 5_000_000)));
        queue.enqueue(SyncJobType.GAME_TAGS, id, 3);

        worker.processOne();

        assertThat(jdbc.queryForObject("SELECT tags_status FROM game", String.class)).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM game_tag", Integer.class)).isEqualTo(1);
        verify(rateLimiter).tryAcquire("STEAMSPY");
    }

    @Test
    void theSweeperQueuesBothFichaAndTagsMostPopularFirst() {
        long small = steamGame("Chico", "1");
        long big = steamGame("Grande", "2");
        jdbc.update("UPDATE game SET owners_estimate = 100 WHERE id = ?", small);
        jdbc.update("UPDATE game SET owners_estimate = 100000000 WHERE id = ?", big);

        new CatalogSweeper(new com.gonza.quejugamos.catalog.CatalogEnrichmentPlanner(
                org.springframework.jdbc.core.simple.JdbcClient.create(jdbc)), workerProperties(1)).sweep();

        assertThat(jdbc.queryForList("SELECT type || ':' || subject_id FROM sync_job ORDER BY type", String.class))
                .containsExactly("CATALOG_ENRICH:" + big, "GAME_TAGS:" + big);
    }

    @Test
    void thePriceRefreshUpdatesPricesInBatchesForEnrichedPaidGames() {
        long a = steamGame("A", "10");
        long b = steamGame("B", "20");
        long c = steamGame("C", "30");
        long free = steamGame("Gratis", "40");
        jdbc.update("UPDATE game SET enrichment_status = 'ENRICHED', kind = 'GAME'");
        jdbc.update("UPDATE game SET is_free = true WHERE id = ?", free);
        when(store.prices(List.of("10", "20"))).thenReturn(Map.of(
                "10", PriceLookup.priced(new PriceInfo(999, 999, 0)), "20", PriceLookup.priced(new PriceInfo(499, 999, 50))));
        when(store.prices(List.of("30"))).thenReturn(Map.of("30", PriceLookup.unavailable()));

        int updated = pricingJobs.refreshPrices(100);

        assertThat(updated).isEqualTo(2);
        assertThat(jdbc.queryForList("SELECT game_id || ':' || final_usd_cents FROM price_current ORDER BY game_id", String.class))
                .containsExactly(a + ":999", b + ":499");
        verify(store, never()).prices(List.of("40"));
        assertThat(c).isPositive();
    }

    @Test
    void aFailedPriceBatchDoesNotStopTheOthers() {
        steamGame("A", "10");
        steamGame("B", "20");
        steamGame("C", "30");
        jdbc.update("UPDATE game SET enrichment_status = 'ENRICHED', kind = 'GAME'");
        when(store.prices(List.of("10", "20"))).thenThrow(new ExternalApiException("HTTP 503", true));
        when(store.prices(List.of("30"))).thenReturn(Map.of("30", PriceLookup.priced(new PriceInfo(100, 100, 0))));

        assertThat(pricingJobs.refreshPrices(100)).isEqualTo(1);
    }

    @Test
    void recentPricesAreNotRefreshedAgain() {
        long a = steamGame("A", "10");
        jdbc.update("UPDATE game SET enrichment_status = 'ENRICHED', kind = 'GAME'");
        jdbc.update("INSERT INTO price_current (game_id, region, final_usd_cents, initial_usd_cents) VALUES (?, 'AR', 1, 1)", a);

        assertThat(pricingJobs.refreshPrices(100)).isZero();
        verify(store, never()).prices(anyList());
    }

    @Test
    void theDollarRateIsRecordedAndAFailureIsNotFatal() {
        when(fx.officialSell()).thenReturn(new BigDecimal("1655"));
        pricingJobs.refreshFx();
        assertThat(jdbc.queryForObject("SELECT rate FROM fx_rate", BigDecimal.class)).isEqualByComparingTo("1655");

        when(fx.officialSell()).thenThrow(new ExternalApiException("caido", true));
        pricingJobs.refreshFx();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fx_rate", Integer.class)).isEqualTo(1);
    }

    private static WorkerProperties workerProperties(int sweepBatch) {
        return new WorkerProperties(java.time.Duration.ofHours(1), java.time.Duration.ofMinutes(5), 5, 20,
                java.time.Duration.ofHours(1), sweepBatch, java.time.Duration.ofDays(1), 3);
    }
}
