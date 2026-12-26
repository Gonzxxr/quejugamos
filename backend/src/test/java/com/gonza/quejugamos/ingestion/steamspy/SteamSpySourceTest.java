package com.gonza.quejugamos.ingestion.steamspy;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.gonza.quejugamos.catalog.GameTags;
import com.gonza.quejugamos.ingestion.ExternalApiException;
import com.gonza.quejugamos.observability.ExternalCalls;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/** Con respuestas reales de SteamSpy guardadas en src/test/resources/steamspy. */
@WireMockTest
class SteamSpySourceTest {

    private SteamSpySource source;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wm) {
        source = new SteamSpySource(new SteamSpyProperties(wm.getHttpBaseUrl(), Duration.ofSeconds(2), Duration.ofSeconds(2)));
    }

    private static String fixture(String name) throws IOException {
        return new ClassPathResource("steamspy/" + name).getContentAsString(StandardCharsets.UTF_8);
    }

    private static void respond(int status, String body) {
        WireMock.stubFor(get(urlPathEqualTo("/api.php"))
                .willReturn(aResponse().withStatus(status).withHeader("Content-Type", "application/json").withBody(body)));
    }

    @Test
    void parsesTheRealTagsOfVampireSurvivors() throws IOException {
        respond(200, fixture("appdetails-1794680-vampire-survivors.json"));

        GameTags tags = source.details("1794680").orElseThrow();

        assertThat(tags.tags().keySet()).startsWith("Action Roguelike", "Bullet Hell", "Rogue-lite");
        assertThat(tags.tags().get("Action Roguelike")).isEqualTo(1224);
        assertThat(tags.tags()).hasSizeLessThanOrEqualTo(SteamSpySource.MAX_TAGS);
        assertThat(tags.positiveReviews()).isEqualTo(250518);
        assertThat(tags.ownersEstimate()).isEqualTo(5_000_000L);
    }

    @Test
    void anUnknownGameIsEmptyNotAnError() throws IOException {
        // Respuesta real: name null y "tags": [] (lista, no objeto).
        respond(200, fixture("appdetails-missing.json"));

        assertThat(source.details("99999999")).isEmpty();
    }

    @Test
    void parsesOwnerRanges() {
        assertThat(SteamSpySource.parseOwners("5,000,000 .. 10,000,000")).isEqualTo(5_000_000L);
        assertThat(SteamSpySource.parseOwners("0 .. 20,000")).isZero();
        assertThat(SteamSpySource.parseOwners("raro")).isZero();
        assertThat(SteamSpySource.parseOwners(null)).isZero();
    }

    @Test
    void errorsAreRetryableOnlyWhenItMakesSense() {
        respond(429, "");
        assertThatThrownBy(() -> source.details("1"))
                .isInstanceOfSatisfying(ExternalApiException.class, e -> assertThat(e.isRetryable()).isTrue());
        respond(503, "");
        assertThatThrownBy(() -> source.details("1"))
                .isInstanceOfSatisfying(ExternalApiException.class, e -> assertThat(e.isRetryable()).isTrue());
        respond(404, "");
        assertThatThrownBy(() -> source.details("1"))
                .isInstanceOfSatisfying(ExternalApiException.class, e -> assertThat(e.isRetryable()).isFalse());
        respond(200, "[]");
        assertThatThrownBy(() -> source.details("1")).isInstanceOf(ExternalApiException.class);
    }

    @Test
    void anErrorSentAsAPageWithStatus200IsRetryable() {
        // Respuesta real del 22 dic 2026, con la base de SteamSpy saturada: estado 200 y texto en vez de JSON.
        WireMock.stubFor(get(urlPathEqualTo("/api.php")).willReturn(aResponse().withStatus(200)
                .withHeader("Content-Type", "text/html; charset=UTF-8").withBody("Connection failed: Too many connections")));

        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        Metrics.addRegistry(meters);
        try {
            assertThatThrownBy(() -> source.details("1")).isInstanceOfSatisfying(ExternalApiException.class, e -> {
                assertThat(e.isRetryable()).isTrue();
                assertThat(e.getMessage()).contains("Too many connections");
            });
            // Para HTTP salio bien; en las metricas tiene que figurar como falla (D-45).
            assertThat(meters.get(ExternalCalls.NAME).tags("provider", "steamspy", "operation", "tags", "outcome", "retryable").timer().count())
                    .isEqualTo(1);
        } finally {
            Metrics.removeRegistry(meters);
        }
    }

    @Test
    void aBrokenJsonIsRetryable() {
        respond(200, "{\"1\": {\"appid\"");

        assertThatThrownBy(() -> source.details("1"))
                .isInstanceOfSatisfying(ExternalApiException.class, e -> assertThat(e.isRetryable()).isTrue());
    }
}
