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
import com.gonza.quejugamos.identity.ProfileVisibility;
import com.gonza.quejugamos.ingestion.ExternalApiException;
import com.gonza.quejugamos.library.LibraryFetchResult;
import com.gonza.quejugamos.library.OwnedGame;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@WireMockTest
class SteamLibrarySourceTest {

    private static final String PATH = "/IPlayerService/GetOwnedGames/v1/";

    private SteamLibrarySource source;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wm) {
        source = sourceWithKey(wm, "secret-key");
    }

    private static SteamLibrarySource sourceWithKey(WireMockRuntimeInfo wm, String key) {
        return new SteamLibrarySource(
                new SteamProperties(key, wm.getHttpBaseUrl(), Duration.ofSeconds(2), Duration.ofSeconds(2)));
    }

    private static void stub(int status, String body) {
        com.github.tomakehurst.wiremock.client.WireMock.stubFor(get(urlPathEqualTo(PATH))
                .willReturn(aResponse().withStatus(status).withHeader("Content-Type", "application/json").withBody(body)));
    }

    @Test
    void parsesAPublicLibrary() {
        stub(200, """
                {"response":{"game_count":2,"games":[
                  {"appid":730,"name":"Counter-Strike 2","playtime_forever":600,"playtime_2weeks":120,"rtime_last_played":1700000000,"img_icon_url":"x"},
                  {"appid":570,"name":"Dota 2","playtime_forever":0,"rtime_last_played":0}
                ]}}
                """);

        LibraryFetchResult result = source.fetch("76561198000000001");

        assertThat(result.visibility()).isEqualTo(ProfileVisibility.PUBLIC);
        assertThat(result.games()).containsExactly(
                new OwnedGame("730", "Counter-Strike 2", 600, 120, Instant.ofEpochSecond(1700000000)),
                new OwnedGame("570", "Dota 2", 0, 0, null));
    }

    @Test
    void sendsTheSteamIdAndKeyAndAsksForGameNames() {
        stub(200, "{\"response\":{\"game_count\":0}}");

        source.fetch("76561198000000001");

        com.github.tomakehurst.wiremock.client.WireMock.verify(getRequestedFor(urlPathEqualTo(PATH))
                .withQueryParam("steamid", equalTo("76561198000000001"))
                .withQueryParam("key", equalTo("secret-key"))
                .withQueryParam("include_appinfo", equalTo("true"))
                .withQueryParam("include_played_free_games", equalTo("true")));
    }

    @Test
    void anEmptyResponseObjectMeansAPrivateProfile() {
        stub(200, "{\"response\":{}}");

        LibraryFetchResult result = source.fetch("76561198000000001");

        assertThat(result.visibility()).isEqualTo(ProfileVisibility.PRIVATE);
        assertThat(result.games()).isEmpty();
    }

    @Test
    void aPublicProfileWithZeroGamesIsNotPrivate() {
        stub(200, "{\"response\":{\"game_count\":0}}");

        LibraryFetchResult result = source.fetch("76561198000000001");

        assertThat(result.visibility()).isEqualTo(ProfileVisibility.PUBLIC);
        assertThat(result.games()).isEmpty();
    }

    @Test
    void tooManyRequestsIsRetryable() {
        stub(429, "");

        assertThatThrownBy(() -> source.fetch("1"))
                .isInstanceOfSatisfying(ExternalApiException.class, e -> assertThat(e.isRetryable()).isTrue());
    }

    @Test
    void serverErrorIsRetryable() {
        stub(503, "");

        assertThatThrownBy(() -> source.fetch("1"))
                .isInstanceOfSatisfying(ExternalApiException.class, e -> assertThat(e.isRetryable()).isTrue());
    }

    @Test
    void invalidKeyIsNotRetryableAndTheErrorNeverLeaksTheKey() {
        stub(403, "Forbidden");

        assertThatThrownBy(() -> source.fetch("1"))
                .isInstanceOfSatisfying(ExternalApiException.class, e -> {
                    assertThat(e.isRetryable()).isFalse();
                    assertThat(e.getMessage()).contains("403").doesNotContain("secret-key");
                });
    }

    @Test
    void unreachableSteamIsRetryable(WireMockRuntimeInfo wm) {
        SteamLibrarySource unreachable = new SteamLibrarySource(
                new SteamProperties("k", "http://localhost:1", Duration.ofMillis(500), Duration.ofMillis(500)));

        assertThatThrownBy(() -> unreachable.fetch("1"))
                .isInstanceOfSatisfying(ExternalApiException.class, e -> assertThat(e.isRetryable()).isTrue());
    }

    @Test
    void missingKeyFailsWithoutCallingSteam(WireMockRuntimeInfo wm) {
        SteamLibrarySource noKey = sourceWithKey(wm, "");

        assertThatThrownBy(() -> noKey.fetch("1"))
                .isInstanceOfSatisfying(ExternalApiException.class, e -> {
                    assertThat(e.isRetryable()).isFalse();
                    assertThat(e.getMessage()).contains("STEAM_API_KEY");
                });
    }

    @Test
    void propertiesToStringHidesTheKey() {
        SteamProperties props = new SteamProperties("secret-key", "http://x", Duration.ofSeconds(1), Duration.ofSeconds(1));

        assertThat(props.toString()).doesNotContain("secret-key");
    }
}
