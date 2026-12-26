package com.gonza.quejugamos.ingestion.steam;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.gonza.quejugamos.catalog.ListedGame;
import com.gonza.quejugamos.ingestion.ExternalApiException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ClassPathResource;

@WireMockTest
class SteamTopSellersSourceTest {

    private SteamTopSellersSource source;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wm) {
        source = new SteamTopSellersSource(new SteamStoreProperties(
                wm.getHttpBaseUrl(), "english", "ar", Duration.ofSeconds(2), Duration.ofSeconds(2)));
    }

    private static void respond(int status, String body) {
        WireMock.stubFor(get(urlPathEqualTo("/search/results/"))
                .willReturn(aResponse().withStatus(status).withHeader("Content-Type", "application/json; charset=utf-8").withBody(body)));
    }

    private static String page(int total, String rows) {
        return "{\"success\":1,\"results_html\":\"" + rows + "\",\"total_count\":" + total + ",\"start\":0}";
    }

    private void assertFails(boolean retryable) {
        assertThatThrownBy(() -> source.topSellers(0)).isInstanceOfSatisfying(
                ExternalApiException.class, e -> assertThat(e.isRetryable()).isEqualTo(retryable));
    }

    @Test
    void parsesARealPage() throws IOException {
        // Respuesta real del 26 dic 2026, recortada a cuatro filas.
        respond(200, new ClassPathResource("steam-store/top-sellers-page-0-4rows.json").getContentAsString(StandardCharsets.UTF_8));

        assertThat(source.topSellers(0)).hasSize(4)
                .contains(new ListedGame("730", "Counter-Strike 2"), new ListedGame("5335510", "Moon Sweepers"));
    }

    @Test
    void asksForTheGamesOfThatPageOnly() {
        respond(200, page(6918, "<a data-ds-appid='1'><span class='title'>Uno</span></a>"));

        source.topSellers(7);

        WireMock.verify(getRequestedFor(urlPathEqualTo("/search/results/"))
                .withQueryParam("start", equalTo("700")).withQueryParam("count", equalTo("100"))
                .withQueryParam("filter", equalTo("topsellers")).withQueryParam("category1", equalTo("998"))
                .withQueryParam("cc", equalTo("ar")).withQueryParam("l", equalTo("english")));
    }

    @Test
    void bundlesAndRowsWithoutANameAreSkipped() {
        respond(200, page(4, "<a data-ds-appid='10,20'><span class='title'>Pack</span></a><a data-ds-appid='30'></a>"
                + "<a data-ds-bundleid='5'><span class='title'>Bundle</span></a>"
                + "<a data-ds-appid='40'><span class='title'>Tom &amp; Jerry</span></a>"));

        assertThat(source.topSellers(0)).containsExactly(new ListedGame("40", "Tom & Jerry"));
    }

    @Test
    void afterTheEndThePageIsEmpty() {
        respond(200, page(150, "<!-- List Items -->"));

        assertThat(source.topSellers(2)).isEmpty();
    }

    @Test
    void aPageWithoutRecognizableGamesIsAFailureNotAnEmptyPage() {
        respond(200, page(6918, "<div class='otro-formato'>Dota 2</div>"));
        assertFails(true);
        respond(200, page(0, ""));
        assertFails(true);
    }

    @ParameterizedTest
    @CsvSource({"429,true", "403,true", "503,true", "404,false"})
    void errorsAreRetryableOnlyWhenItMakesSense(int status, boolean retryable) {
        respond(status, "");
        assertFails(retryable);
    }

    @Test
    void somethingThatIsNotTheExpectedJsonIsRetryable() {
        respond(200, "[]");
        assertFails(true);
        respond(200, "{\"success\": 1, \"resu");
        assertFails(true);
        WireMock.stubFor(get(urlPathEqualTo("/search/results/"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "text/html").withBody("<html>Mantenimiento</html>")));
        assertFails(true);
    }
}
