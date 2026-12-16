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
import com.gonza.quejugamos.ingestion.ExternalApiException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@WireMockTest
class SteamFriendsSourceTest {

    private static final String PATH = "/ISteamUser/GetFriendList/v1/";
    private static final String ID = "76561198000000001";

    private SteamFriendsSource source;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wm) {
        source = new SteamFriendsSource(
                new SteamProperties("secret-key", wm.getHttpBaseUrl(), Duration.ofSeconds(2), Duration.ofSeconds(2)));
    }

    private static void stub(int status, String body) {
        stubFor(get(urlPathEqualTo(PATH))
                .willReturn(aResponse().withStatus(status).withHeader("Content-Type", "application/json").withBody(body)));
    }

    @Test
    void readsTheFriendsSteamIds() {
        stub(200, """
                {"friendslist":{"friends":[
                  {"steamid":"76561198000000002","relationship":"friend","friend_since":1600000000},
                  {"steamid":"76561198000000003","relationship":"friend","friend_since":1600000001}
                ]}}
                """);

        assertThat(source.fetch(ID)).contains(List.of("76561198000000002", "76561198000000003"));
        verify(getRequestedFor(urlPathEqualTo(PATH))
                .withQueryParam("steamid", equalTo(ID))
                .withQueryParam("relationship", equalTo("friend"))
                .withQueryParam("key", equalTo("secret-key")));
    }

    @Test
    void aPrivateFriendsListIsNotAnError() {
        stub(401, "<html>Unauthorized</html>");

        assertThat(source.fetch(ID)).isEmpty();
    }

    @Test
    void anAccountWithoutFriendsHasAnEmptyList() {
        stub(200, "{}");

        assertThat(source.fetch(ID)).contains(List.of());
    }

    @Test
    void anythingThatIsNotASteamIdIsDropped() {
        stub(200, """
                {"friendslist":{"friends":[{"steamid":"76561198000000002"},{"steamid":"1 OR 1=1"},{"steamid":null},
                  {"steamid":"76561198000000002"}]}}
                """);

        assertThat(source.fetch(ID)).contains(List.of("76561198000000002"));
    }

    @Test
    void aServerErrorIsRetryableAndDoesNotLeakTheKey() {
        stub(503, "busy");

        assertThatThrownBy(() -> source.fetch(ID))
                .isInstanceOfSatisfying(ExternalApiException.class, e -> assertThat(e.isRetryable()).isTrue())
                .hasMessageNotContaining("secret-key");
    }
}
