package com.gonza.quejugamos.auth;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.notMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.gonza.quejugamos.auth.AuthTestSupport.REDIRECT;
import static com.gonza.quejugamos.auth.AuthTestSupport.STATE;
import static com.gonza.quejugamos.auth.AuthTestSupport.STEAM_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.gonza.quejugamos.common.AuthException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

@WireMockTest
class SteamOpenIdVerifierTest {

    private static final String PATH = "/openid/login";

    private SteamOpenIdVerifier verifier;
    private String steamUrl;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wm) {
        steamUrl = wm.getHttpBaseUrl() + PATH;
        verifier = new SteamOpenIdVerifier(AuthTestSupport.properties(steamUrl));
    }

    /** Lo que Steam le devolveria al navegador despues de un login correcto. */
    private Map<String, String> validParams() {
        String claimed = "https://steamcommunity.com/openid/id/" + STEAM_ID;
        Map<String, String> p = new HashMap<>();
        p.put("state", STATE);
        p.put("redirect_uri", REDIRECT);
        p.put("openid.ns", "http://specs.openid.net/auth/2.0");
        p.put("openid.mode", "id_res");
        p.put("openid.op_endpoint", steamUrl);
        p.put("openid.claimed_id", claimed);
        p.put("openid.identity", claimed);
        p.put("openid.return_to", returnToWeSent());
        p.put("openid.response_nonce", "2026-12-13T00:00:00Zabc");
        p.put("openid.assoc_handle", "1234567890");
        p.put("openid.signed", "signed,op_endpoint,claimed_id,identity,return_to,response_nonce,assoc_handle");
        p.put("openid.sig", "firma=");
        return p;
    }

    private String returnToWeSent() {
        URI login = verifier.loginUrl(STATE, REDIRECT);
        String encoded = UriComponentsBuilder.fromUri(login).build().getQueryParams().getFirst("openid.return_to");
        return UriUtils.decode(encoded, StandardCharsets.UTF_8);
    }

    private void steamSays(String body) {
        com.github.tomakehurst.wiremock.client.WireMock.stubFor(post(urlPathEqualTo(PATH))
                .willReturn(aResponse().withStatus(200).withBody("ns:http://specs.openid.net/auth/2.0\n" + body + "\n")));
    }

    private void assertRejectedWithoutAskingSteam(Map<String, String> params) {
        assertThatThrownBy(() -> verifier.verify(params, STATE, REDIRECT)).isInstanceOf(AuthException.class);
        com.github.tomakehurst.wiremock.client.WireMock.verify(0, postRequestedFor(urlPathEqualTo(PATH)));
    }

    @Test
    void returnsTheSteamIdWhenSteamConfirmsTheResponse() {
        steamSays("is_valid:true");

        assertThat(verifier.verify(validParams(), STATE, REDIRECT)).isEqualTo(STEAM_ID);
    }

    @Test
    void asksSteamToCheckTheResponseWithCheckAuthenticationAndTheSignedFields() {
        steamSays("is_valid:true");

        verifier.verify(validParams(), STATE, REDIRECT);

        com.github.tomakehurst.wiremock.client.WireMock.verify(postRequestedFor(urlPathEqualTo(PATH))
                .withRequestBody(containing("openid.mode=check_authentication"))
                .withRequestBody(notMatching(".*openid\\.mode=id_res.*"))
                .withRequestBody(containing("openid.sig=firma%3D"))
                .withRequestBody(containing("openid.response_nonce=")));
    }

    @Test
    void doesNotForwardOurOwnParametersToSteam() {
        steamSays("is_valid:true");

        verifier.verify(validParams(), STATE, REDIRECT);

        com.github.tomakehurst.wiremock.client.WireMock.verify(postRequestedFor(urlPathEqualTo(PATH))
                .withRequestBody(notMatching(".*(^|&)state=.*"))
                .withRequestBody(notMatching(".*redirect_uri=.*")));
    }

    @Test
    void rejectsAResponseSteamDoesNotRecognise() {
        steamSays("is_valid:false");

        assertThatThrownBy(() -> verifier.verify(validParams(), STATE, REDIRECT)).isInstanceOf(AuthException.class);
    }

    @Test
    void rejectsAnEmptyAnswerFromSteam() {
        steamSays("");

        assertThatThrownBy(() -> verifier.verify(validParams(), STATE, REDIRECT)).isInstanceOf(AuthException.class);
    }

    @Test
    void rejectsWhenSteamCannotBeReachedInsteadOfTrustingTheResponse() {
        com.github.tomakehurst.wiremock.client.WireMock.stubFor(
                post(urlPathEqualTo(PATH)).willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> verifier.verify(validParams(), STATE, REDIRECT)).isInstanceOf(AuthException.class);
    }

    @Test
    void rejectsAnIdentityThatIsNotASteamProfile() {
        Map<String, String> p = validParams();
        p.put("openid.claimed_id", "https://evil.com/openid/id/" + STEAM_ID);
        p.put("openid.identity", "https://evil.com/openid/id/" + STEAM_ID);

        assertRejectedWithoutAskingSteam(p);
    }

    @Test
    void rejectsASteamIdThatIsNotSeventeenDigits() {
        Map<String, String> p = validParams();
        p.put("openid.claimed_id", "https://steamcommunity.com/openid/id/1234567890123456");
        p.put("openid.identity", "https://steamcommunity.com/openid/id/1234567890123456");

        assertRejectedWithoutAskingSteam(p);
    }

    @Test
    void rejectsASteamIdWithTrailingJunk() {
        Map<String, String> p = validParams();
        p.put("openid.claimed_id", "https://steamcommunity.com/openid/id/" + STEAM_ID + "/../x");
        p.put("openid.identity", "https://steamcommunity.com/openid/id/" + STEAM_ID + "/../x");

        assertRejectedWithoutAskingSteam(p);
    }

    @Test
    void rejectsWhenIdentityAndClaimedIdDiffer() {
        Map<String, String> p = validParams();
        p.put("openid.identity", "https://steamcommunity.com/openid/id/76561198000000439");

        assertRejectedWithoutAskingSteam(p);
    }

    @Test
    void rejectsACancelledLogin() {
        Map<String, String> p = validParams();
        p.put("openid.mode", "cancel");

        assertRejectedWithoutAskingSteam(p);
    }

    @Test
    void rejectsAResponseFromAnotherEndpoint() {
        Map<String, String> p = validParams();
        p.put("openid.op_endpoint", "https://evil.com/openid/login");

        assertRejectedWithoutAskingSteam(p);
    }

    @Test
    void rejectsAReturnToForADifferentState() {
        Map<String, String> p = validParams();
        p.put("openid.return_to", UriComponentsBuilder.fromUriString(returnToWeSent())
                .replaceQueryParam("state", "otro-estado-1234567890").build().encode().toUriString());

        assertRejectedWithoutAskingSteam(p);
    }

    @Test
    void rejectsAReturnToForADifferentRedirectUri() {
        Map<String, String> p = validParams();
        p.put("openid.return_to", UriComponentsBuilder.fromUriString(returnToWeSent())
                .replaceQueryParam("redirect_uri", "http://127.0.0.1:9999/callback").build().encode().toUriString());

        assertRejectedWithoutAskingSteam(p);
    }

    @Test
    void rejectsAReturnToThatPointsToAnotherHost() {
        Map<String, String> p = validParams();
        p.put("openid.return_to", "http://evil.com/api/v1/auth/steam/callback?state=" + STATE + "&redirect_uri=" + REDIRECT);

        assertRejectedWithoutAskingSteam(p);
    }

    @Test
    void rejectsAMissingReturnTo() {
        Map<String, String> p = validParams();
        p.remove("openid.return_to");

        assertRejectedWithoutAskingSteam(p);
    }

    @Test
    void rejectsAnEmptyCallback() {
        assertRejectedWithoutAskingSteam(new HashMap<>());
    }

    @Test
    void loginUrlCarriesOurCallbackAndAsksSteamToIdentifyTheUser() {
        URI url = verifier.loginUrl(STATE, REDIRECT);
        var query = UriComponentsBuilder.fromUri(url).build().getQueryParams();

        assertThat(url.toString()).startsWith(steamUrl + "?");
        assertThat(query.getFirst("openid.mode")).isEqualTo("checkid_setup");
        assertThat(query.getFirst("openid.realm")).isEqualTo(AuthTestSupport.BASE_URL);
        assertThat(returnToWeSent())
                .startsWith(AuthTestSupport.BASE_URL + "/api/v1/auth/steam/callback?")
                .contains("state=" + STATE)
                .contains("redirect_uri=" + REDIRECT);
    }
}
