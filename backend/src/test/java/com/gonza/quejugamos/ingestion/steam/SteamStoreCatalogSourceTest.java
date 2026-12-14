package com.gonza.quejugamos.ingestion.steam;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.gonza.quejugamos.catalog.CatalogEntry;
import com.gonza.quejugamos.ingestion.ExternalApiException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/** Se prueba con respuestas reales de la tienda de Steam guardadas en src/test/resources/steam-store. */
@WireMockTest
class SteamStoreCatalogSourceTest {

    private static final String PATH = "/api/appdetails";

    private SteamStoreCatalogSource source;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wm) {
        source = sourceFor(wm.getHttpBaseUrl());
    }

    private static SteamStoreCatalogSource sourceFor(String baseUrl) {
        return new SteamStoreCatalogSource(
                new SteamStoreProperties(baseUrl, "english", "ar", Duration.ofSeconds(2), Duration.ofSeconds(2)));
    }

    private static String fixture(String name) throws IOException {
        return new ClassPathResource("steam-store/" + name).getContentAsString(StandardCharsets.UTF_8);
    }

    private static void respond(int status, String body) {
        com.github.tomakehurst.wiremock.client.WireMock.stubFor(get(urlPathEqualTo(PATH))
                .willReturn(aResponse().withStatus(status).withHeader("Content-Type", "application/json").withBody(body)));
    }

    private static String app(String id, String dataJson) {
        return "{\"" + id + "\":{\"success\":true,\"data\":" + dataJson + "}}";
    }

    private CatalogEntry fetchFixture(String id, String file) throws IOException {
        respond(200, fixture(file));
        return source.fetch(id).orElseThrow();
    }

    // --- datos reales ---

    @Test
    void aVrOnlyGameIsMarkedAsSuch() throws IOException {
        CatalogEntry vr = fetchFixture("1363430", "appdetails-1363430-propagation-vr.json");
        CatalogEntry cs2 = fetchFixture("730", "appdetails-730-cs2.json");

        assertThat(vr.name()).isEqualTo("Propagation VR");
        assertThat(vr.modes().vrOnly()).isTrue();
        assertThat(cs2.modes().vrOnly()).isFalse();
    }

    @Test
    void parsesCounterStrike2() throws IOException {
        CatalogEntry e = fetchFixture("730", "appdetails-730-cs2.json");

        assertThat(e.externalId()).isEqualTo("730");
        assertThat(e.name()).isEqualTo("Counter-Strike 2");
        assertThat(e.kind()).isEqualTo("GAME");
        assertThat(e.free()).isTrue();
        assertThat(e.earlyAccess()).isFalse();
        assertThat(e.releaseDate()).isEqualTo(LocalDate.of(2012, 8, 21));
        assertThat(e.coverUrl()).startsWith("https://");
        // "Free To Play" no es un genero: lo cubre is_free.
        assertThat(e.genres()).containsExactly("Action");
        // CS2 es multijugador pero la tienda no lo marca como PvP ni como Co-op.
        assertThat(e.modes().multiplayer()).isTrue();
        assertThat(e.modes().pvp()).isFalse();
        assertThat(e.modes().coop()).isFalse();
        assertThat(e.modes().singleplayer()).isFalse();
    }

    @Test
    void theDescriptionsAreCleanPlainText() throws IOException {
        CatalogEntry e = fetchFixture("730", "appdetails-730-cs2.json");

        assertThat(e.shortDescription()).startsWith("For over two decades, Counter-Strike").doesNotContain("<");
        assertThat(e.description()).isNotBlank().doesNotContain("<").doesNotContain("bb_").doesNotContain("http");
    }

    @Test
    void parsesTheRequirementsOfCounterStrike2() throws IOException {
        CatalogEntry e = fetchFixture("730", "appdetails-730-cs2.json");

        assertThat(e.requirements()).isNotNull();
        assertThat(e.requirements().ramMb()).isEqualTo(8 * 1024);
        assertThat(e.requirements().storageMb()).isEqualTo(85 * 1024);
        assertThat(e.requirements().cpuText()).contains("i5 750");
        assertThat(e.requirements().gpuText()).contains("DirectX 11");
        assertThat(e.requirements().rawMinimum()).startsWith("Minimum:").doesNotContain("<");
    }

    @Test
    void parsesVampireSurvivorsAsASinglePlayerAndOnlineCoopGame() throws IOException {
        CatalogEnrichmentAssertions.vampireSurvivors(fetchFixture("1794680", "appdetails-1794680-vampire-survivors.json"));
    }

    @Test
    void parsesRobRunAsFreeEarlyAccessWithPvpAndCoop() throws IOException {
        CatalogEntry e = fetchFixture("4262460", "appdetails-4262460-rob-run.json");

        assertThat(e.name()).isEqualTo("ROB RUN");
        assertThat(e.free()).isTrue();
        // "Early Access" llega como genero; aca es una marca aparte y no un genero.
        assertThat(e.earlyAccess()).isTrue();
        assertThat(e.genres()).containsExactly("Action", "Massively Multiplayer", "RPG", "Simulation");
        assertThat(e.releaseDate()).isEqualTo(LocalDate.of(2026, 11, 4));
        assertThat(e.modes().pvp()).isTrue();
        assertThat(e.modes().pvpOnline()).isTrue();
        assertThat(e.modes().coopOnline()).isTrue();
        assertThat(e.modes().singleplayer()).isFalse();
        assertThat(e.requirements().ramMb()).isEqualTo(12 * 1024);
    }

    @Test
    void aGameSteamDoesNotHaveIsEmptyNotAnError() throws IOException {
        respond(200, fixture("appdetails-unavailable.json"));

        assertThat(source.fetch("99999999")).isEqualTo(Optional.empty());
    }

    // --- el pedido ---

    @Test
    void asksForTheAppInEnglishAndSendsNoCredentials() throws IOException {
        respond(200, fixture("appdetails-730-cs2.json"));

        source.fetch("730");

        com.github.tomakehurst.wiremock.client.WireMock.verify(getRequestedFor(urlPathEqualTo(PATH))
                .withQueryParam("appids", equalTo("730"))
                .withQueryParam("l", equalTo("english"))
                .withoutQueryParam("key"));
    }

    // --- precios ---

    @Test
    void readsTheArgentinePriceInDollarsFromTheFicha() throws IOException {
        // Dato real: en Argentina Steam cobra en USD.
        CatalogEntry vs = fetchFixture("1794680", "appdetails-1794680-vampire-survivors.json");

        assertThat(vs.price()).isEqualTo(new com.gonza.quejugamos.pricing.PriceInfo(349, 349, 0));
        com.github.tomakehurst.wiremock.client.WireMock.verify(getRequestedFor(urlPathEqualTo(PATH)).withQueryParam("cc", equalTo("ar")));
    }

    @Test
    void aFreeGameHasNoPrice() throws IOException {
        assertThat(fetchFixture("730", "appdetails-730-cs2.json").price()).isNull();
    }

    @Test
    void pricesInBatchFromARealResponse() throws IOException {
        respond(200, fixture("prices-batch-ar.json"));

        var prices = source.prices(java.util.List.of("1794680", "730", "1245620"));

        assertThat(prices.get("1794680")).isEqualTo(com.gonza.quejugamos.pricing.PriceLookup.priced(
                new com.gonza.quejugamos.pricing.PriceInfo(349, 349, 0)));
        // CS2 es gratis: la tienda devuelve "data": [].
        assertThat(prices.get("730").status()).isEqualTo(com.gonza.quejugamos.pricing.PriceLookup.Status.NO_PRICE);
        assertThat(prices.get("1245620").price().finalUsdCents()).isEqualTo(4799);
        com.github.tomakehurst.wiremock.client.WireMock.verify(getRequestedFor(urlPathEqualTo(PATH))
                .withQueryParam("appids", equalTo("1794680,730,1245620"))
                .withQueryParam("filters", equalTo("price_overview"))
                .withQueryParam("cc", equalTo("ar")));
    }

    @Test
    void batchEdgeCases() {
        assertThat(source.prices(java.util.List.of())).isEmpty();
        assertThatThrownBy(() -> source.prices(java.util.Collections.nCopies(101, "1"))).isInstanceOf(IllegalArgumentException.class);

        respond(200, "{\"1\":{\"success\":false},\"2\":{\"success\":true,\"data\":{\"price_overview\":{\"currency\":\"BRL\",\"final\":100}}}}");
        var prices = source.prices(java.util.List.of("1", "2", "3"));

        assertThat(prices.get("1").status()).isEqualTo(com.gonza.quejugamos.pricing.PriceLookup.Status.UNAVAILABLE);
        // Otra moneda no deberia pasar en Argentina; si pasa, no se usa ese precio.
        assertThat(prices.get("2").status()).isEqualTo(com.gonza.quejugamos.pricing.PriceLookup.Status.NO_PRICE);
        assertThat(prices).doesNotContainKey("3");
    }

    // --- formas raras de la respuesta ---

    @Test
    void emptyRequirementsArrayMeansNoRequirements() {
        respond(200, app("1", "{\"name\":\"X\",\"type\":\"game\",\"pc_requirements\":[]}"));

        assertThat(source.fetch("1").orElseThrow().requirements()).isNull();
    }

    @Test
    void aGameWithNoOptionalFieldsStillParses() {
        respond(200, app("1", "{\"name\":\"Minimo\"}"));

        CatalogEntry e = source.fetch("1").orElseThrow();

        assertThat(e.name()).isEqualTo("Minimo");
        assertThat(e.kind()).isEqualTo("OTHER");
        assertThat(e.genres()).isEmpty();
        assertThat(e.releaseDate()).isNull();
        assertThat(e.metacriticScore()).isNull();
        assertThat(e.requirements()).isNull();
        assertThat(e.free()).isFalse();
        assertThat(e.modes().multiplayer()).isFalse();
    }

    @Test
    void comingSoonHasNoReleaseDate() {
        respond(200, app("1", "{\"name\":\"X\",\"release_date\":{\"coming_soon\":true,\"date\":\"Nov 4, 2027\"}}"));

        assertThat(source.fetch("1").orElseThrow().releaseDate()).isNull();
    }

    @Test
    void imprecisReleaseDatesAreNullInsteadOfInvented() {
        for (String date : new String[] {"2027", "Q1 2027", "Sep 2026", "To be announced", ""}) {
            respond(200, app("1", "{\"name\":\"X\",\"release_date\":{\"coming_soon\":false,\"date\":\"" + date + "\"}}"));

            assertThat(source.fetch("1").orElseThrow().releaseDate()).as(date).isNull();
        }
    }

    @Test
    void bothSteamDateFormatsAreUnderstood() {
        respond(200, app("1", "{\"name\":\"X\",\"release_date\":{\"coming_soon\":false,\"date\":\"3 Mar, 2015\"}}"));
        assertThat(source.fetch("1").orElseThrow().releaseDate()).isEqualTo(LocalDate.of(2015, 3, 3));

        respond(200, app("1", "{\"name\":\"X\",\"release_date\":{\"coming_soon\":false,\"date\":\"Mar 3, 2015\"}}"));
        assertThat(source.fetch("1").orElseThrow().releaseDate()).isEqualTo(LocalDate.of(2015, 3, 3));
    }

    @Test
    void theKindIsMappedFromTheSteamType() {
        record Case(String type, String kind) {
        }
        for (Case c : new Case[] {
            new Case("game", "GAME"), new Case("dlc", "DLC"), new Case("demo", "DEMO"), new Case("software", "SOFTWARE"),
            new Case("music", "MUSIC"), new Case("video", "VIDEO"), new Case("advertising", "ADVERTISING"),
            new Case("mod", "MOD"), new Case("algo-nuevo", "OTHER")
        }) {
            respond(200, app("1", "{\"name\":\"X\",\"type\":\"" + c.type() + "\"}"));

            assertThat(source.fetch("1").orElseThrow().kind()).as(c.type()).isEqualTo(c.kind());
        }
    }

    @Test
    void entitiesInTheShortDescriptionAreDecoded() {
        respond(200, app("1", "{\"name\":\"X\",\"short_description\":\"Un &quot;juego&quot; &amp; mas\"}"));

        assertThat(source.fetch("1").orElseThrow().shortDescription()).isEqualTo("Un \"juego\" & mas");
    }

    @Test
    void theDescriptionFallsBackToTheDetailedOneWhenAboutIsMissing() {
        respond(200, app("1", "{\"name\":\"X\",\"detailed_description\":\"<p>Detalle</p>\"}"));

        assertThat(source.fetch("1").orElseThrow().description()).isEqualTo("Detalle");
    }

    @Test
    void aVeryLongDescriptionIsCapped() {
        respond(200, app("1", "{\"name\":\"X\",\"about_the_game\":\"" + "palabra ".repeat(5000) + "\"}"));

        assertThat(source.fetch("1").orElseThrow().description()).hasSizeLessThanOrEqualTo(10_000);
    }

    @Test
    void duplicatedGenresAreRemoved() {
        respond(200, app("1", "{\"name\":\"X\",\"genres\":[{\"description\":\"Action\"},{\"description\":\"Action\"},{\"description\":\"Indie\"}]}"));

        assertThat(source.fetch("1").orElseThrow().genres()).containsExactly("Action", "Indie");
    }

    // --- errores ---

    @Test
    void rateLimitingForbiddenAndServerErrorsAreRetryable() {
        for (int status : new int[] {429, 403, 500, 503}) {
            respond(status, "");

            assertThatThrownBy(() -> source.fetch("1")).as("HTTP " + status)
                    .isInstanceOfSatisfying(ExternalApiException.class, e -> assertThat(e.isRetryable()).isTrue());
        }
    }

    @Test
    void aBadRequestIsNotRetryable() {
        respond(400, "");

        assertThatThrownBy(() -> source.fetch("1"))
                .isInstanceOfSatisfying(ExternalApiException.class, e -> assertThat(e.isRetryable()).isFalse());
    }

    @Test
    void anUnreachableStoreIsRetryable() {
        SteamStoreCatalogSource unreachable = sourceFor("http://localhost:1");

        assertThatThrownBy(() -> unreachable.fetch("1"))
                .isInstanceOfSatisfying(ExternalApiException.class, e -> assertThat(e.isRetryable()).isTrue());
    }

    @Test
    void anAnswerThatDoesNotMentionTheGameIsRetriedBecauseItCouldBeThrottling() {
        for (String body : new String[] {"{}", "null", "[]", "{\"1\":null}", "{\"2\":{\"success\":true}}"}) {
            respond(200, body);

            assertThatThrownBy(() -> source.fetch("1")).as(body)
                    .isInstanceOfSatisfying(ExternalApiException.class, e -> assertThat(e.isRetryable()).isTrue());
        }
    }

    @Test
    void successTrueWithoutDataIsTreatedAsUnavailable() {
        respond(200, "{\"1\":{\"success\":true}}");

        assertThat(source.fetch("1")).isEmpty();
    }

    /** Comprobaciones de Vampire Survivors, aparte para que el test principal se lea facil. */
    private static final class CatalogEnrichmentAssertions {
        static void vampireSurvivors(CatalogEntry e) {
            assertThat(e.name()).isEqualTo("Vampire Survivors");
            assertThat(e.free()).isFalse();
            assertThat(e.earlyAccess()).isFalse();
            assertThat(e.releaseDate()).isEqualTo(LocalDate.of(2022, 10, 20));
            assertThat(e.genres()).containsExactly("Action", "Casual", "Indie", "RPG");
            assertThat(e.modes().singleplayer()).isTrue();
            assertThat(e.modes().multiplayer()).isTrue();
            assertThat(e.modes().coop()).isTrue();
            assertThat(e.modes().coopOnline()).isTrue();
            assertThat(e.modes().coopLocal()).isFalse();
            assertThat(e.modes().pvp()).isFalse();
            assertThat(e.metacriticScore()).isBetween(0, 100);
            assertThat(e.requirements().ramMb()).isEqualTo(1024);
        }
    }
}
