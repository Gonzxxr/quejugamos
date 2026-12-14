package com.gonza.quejugamos.ingestion.steam;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.gonza.quejugamos.identity.PlayerProfile;
import com.gonza.quejugamos.ingestion.ExternalApiException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@WireMockTest
class SteamProfileSourceTest {

    private static final String PATH = "/ISteamUser/GetPlayerSummaries/v2/";
    private static final String ID = "76561198000000001";

    private SteamProfileSource source;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wm) {
        source = new SteamProfileSource(
                new SteamProperties("secret-key", wm.getHttpBaseUrl(), Duration.ofSeconds(2), Duration.ofSeconds(2)));
    }

    private static void stub(int status, String body) {
        stubFor(get(urlPathEqualTo(PATH))
                .willReturn(aResponse().withStatus(status).withHeader("Content-Type", "application/json").withBody(body)));
    }

    private static String fixture() throws IOException {
        try (var in = SteamProfileSourceTest.class.getResourceAsStream("/steam/player-summaries.json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void readsTheNameAndTheLargestAvatar() throws IOException {
        stub(200, fixture());

        assertThat(source.fetch(ID)).contains(new PlayerProfile(
                "Jugador de Prueba",
                "https://avatars.steamstatic.com/0123456789abcdef0123456789abcdef01234567_full.jpg"));
        verify(getRequestedFor(urlPathEqualTo(PATH))
                .withQueryParam("steamids", equalTo(ID))
                .withQueryParam("key", equalTo("secret-key")));
    }

    @Test
    void anUnknownSteamIdHasNoProfile() {
        stub(200, "{\"response\":{\"players\":[]}}");

        assertThat(source.fetch(ID)).isEmpty();
    }

    @Test
    void anAvatarOutsideSteamIsDropped() {
        stub(200, """
                {"response":{"players":[{"steamid":"%s","personaname":"X","avatarfull":"http://evil.example/a.jpg"}]}}
                """.formatted(ID));

        assertThat(source.fetch(ID)).contains(new PlayerProfile("X", null));
    }

    @Test
    void aBlankNameIsNotUsedAndALongOneIsCut() {
        stub(200, """
                {"response":{"players":[{"steamid":"%s","personaname":"   ","avatarfull":null}]}}
                """.formatted(ID));
        assertThat(source.fetch(ID)).isEmpty();

        stub(200, """
                {"response":{"players":[{"steamid":"%s","personaname":"%s"}]}}
                """.formatted(ID, "a".repeat(150)));
        assertThat(source.fetch(ID).orElseThrow().displayName()).hasSize(100);
    }

    @Test
    void aSteamFailureIsRetryableAndDoesNotLeakTheKey() {
        stub(503, "");

        assertThatThrownBy(() -> source.fetch(ID))
                .isInstanceOf(ExternalApiException.class)
                .hasMessageNotContaining("secret-key")
                .satisfies(e -> assertThat(((ExternalApiException) e).isRetryable()).isTrue());
    }
}
