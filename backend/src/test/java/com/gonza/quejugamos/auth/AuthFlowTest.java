package com.gonza.quejugamos.auth;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.gonza.quejugamos.auth.AuthTestSupport.REDIRECT;
import static com.gonza.quejugamos.auth.AuthTestSupport.STATE;
import static com.gonza.quejugamos.auth.AuthTestSupport.STEAM_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

@AutoConfigureMockMvc
class AuthFlowTest extends IntegrationTestBase {

    @RegisterExtension
    static WireMockExtension steam = WireMockExtension.newInstance()
            .options(WireMockConfiguration.wireMockConfig().dynamicPort())
            .build();

    @DynamicPropertySource
    static void steamOpenId(DynamicPropertyRegistry registry) {
        registry.add("quejugamos.auth.steam-openid-url", () -> steam.baseUrl() + "/openid/login");
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @BeforeEach
    void resetSteam() {
        steam.resetAll();
    }

    private void steamConfirms(boolean valid) {
        steam.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlPathEqualTo("/openid/login"))
                .willReturn(aResponse().withBody("ns:http://specs.openid.net/auth/2.0\nis_valid:" + valid + "\n")));
    }

    /** Arma el callback tal como lo recibiria el backend despues de que Steam devuelve al usuario. */
    private MockHttpServletRequestBuilder callback(String steamId) throws Exception {
        return callback(steamId, STATE);
    }

    /** {@code callbackState} es el state que llega en el callback; el return_to firmado siempre lleva el original. */
    private MockHttpServletRequestBuilder callback(String steamId, String callbackState) throws Exception {
        MvcResult login = mvc.perform(get("/api/v1/auth/steam/login")
                        .param("state", STATE).param("redirect_uri", REDIRECT))
                .andExpect(status().isFound())
                .andReturn();
        URI steamUrl = URI.create(login.getResponse().getHeader("Location"));
        String returnTo = UriUtils.decode(
                UriComponentsBuilder.fromUri(steamUrl).build().getQueryParams().getFirst("openid.return_to"),
                StandardCharsets.UTF_8);
        String claimed = "https://steamcommunity.com/openid/id/" + steamId;

        MockHttpServletRequestBuilder request = get("/api/v1/auth/steam/callback")
                .param("state", callbackState)
                .param("redirect_uri", REDIRECT)
                .param("openid.ns", "http://specs.openid.net/auth/2.0")
                .param("openid.mode", "id_res")
                .param("openid.op_endpoint", steam.baseUrl() + "/openid/login")
                .param("openid.claimed_id", claimed)
                .param("openid.identity", claimed)
                .param("openid.return_to", returnTo)
                .param("openid.response_nonce", "nonce")
                .param("openid.assoc_handle", "handle")
                .param("openid.signed", "signed")
                .param("openid.sig", "sig=");
        return request;
    }

    private Map<String, String> redirectParams(MvcResult result) {
        URI location = URI.create(result.getResponse().getHeader("Location"));
        var params = UriComponentsBuilder.fromUri(location).build().getQueryParams();
        Map<String, String> out = new java.util.HashMap<>();
        params.forEach((k, v) -> out.put(k, UriUtils.decode(v.get(0), StandardCharsets.UTF_8)));
        return out;
    }

    private String exchangeForCode() throws Exception {
        steamConfirms(true);
        MvcResult result = mvc.perform(callback(STEAM_ID)).andExpect(status().isFound()).andReturn();
        return redirectParams(result).get("code");
    }

    private JsonNode login() throws Exception {
        String code = exchangeForCode();
        MvcResult token = mvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("code", code, "state", STATE))))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(token.getResponse().getContentAsString());
    }

    // --- /steam/login ---

    @Test
    void loginRedirectsToSteamAskingToComeBackToOurCallback() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/auth/steam/login")
                        .param("state", STATE).param("redirect_uri", REDIRECT))
                .andExpect(status().isFound())
                .andReturn();

        String location = result.getResponse().getHeader("Location");
        assertThat(location).startsWith(steam.baseUrl() + "/openid/login?");
        var query = UriComponentsBuilder.fromUriString(location).build().getQueryParams();
        assertThat(query.getFirst("openid.mode")).isEqualTo("checkid_setup");
        String returnTo = UriUtils.decode(query.getFirst("openid.return_to"), StandardCharsets.UTF_8);
        assertThat(returnTo).startsWith("http://localhost:8080/api/v1/auth/steam/callback?").contains("state=" + STATE);
    }

    @Test
    void loginRejectsARedirectUriThatIsNotOurs() throws Exception {
        mvc.perform(get("/api/v1/auth/steam/login")
                        .param("state", STATE).param("redirect_uri", "https://evil.com/steal"))
                .andExpect(status().isBadRequest())
                .andExpect(header().doesNotExist("Location"));
    }

    @Test
    void loginRejectsAWeakState() throws Exception {
        mvc.perform(get("/api/v1/auth/steam/login").param("state", "123").param("redirect_uri", REDIRECT))
                .andExpect(status().isBadRequest());
    }

    @Test
    void loginRequiresBothParameters() throws Exception {
        mvc.perform(get("/api/v1/auth/steam/login").param("state", STATE)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/auth/steam/login").param("redirect_uri", REDIRECT)).andExpect(status().isBadRequest());
    }

    // --- /steam/callback ---

    @Test
    void aSuccessfulLoginCreatesTheUserAndQueuesTheFirstSync() throws Exception {
        steamConfirms(true);

        MvcResult result = mvc.perform(callback(STEAM_ID)).andExpect(status().isFound()).andReturn();

        Map<String, String> params = redirectParams(result);
        assertThat(result.getResponse().getHeader("Location")).startsWith(REDIRECT + "?");
        assertThat(params.get("code")).isNotBlank();
        assertThat(params.get("state")).isEqualTo(STATE);
        assertThat(count("app_user")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT external_id FROM linked_account WHERE provider = 'STEAM'", String.class))
                .isEqualTo(STEAM_ID);
        assertThat(jdbc.queryForObject("SELECT type || ':' || priority FROM sync_job", String.class))
                .isEqualTo("LIBRARY_SYNC:1");
    }

    @Test
    void theSameSteamAccountLoggingInAgainDoesNotCreateAnotherUser() throws Exception {
        steamConfirms(true);

        String first = redirectParams(mvc.perform(callback(STEAM_ID)).andReturn()).get("code");
        String second = redirectParams(mvc.perform(callback(STEAM_ID)).andReturn()).get("code");

        assertThat(first).isNotEqualTo(second);
        assertThat(count("app_user")).isEqualTo(1);
        assertThat(count("linked_account")).isEqualTo(1);
        assertThat(count("sync_job")).isEqualTo(1);
    }

    @Test
    void differentSteamAccountsAreDifferentUsers() throws Exception {
        steamConfirms(true);

        mvc.perform(callback(STEAM_ID)).andExpect(status().isFound());
        mvc.perform(callback("76561198000000001")).andExpect(status().isFound());

        assertThat(count("app_user")).isEqualTo(2);
    }

    @Test
    void aForgedResponseNeverCreatesAUserAndComesBackAsAnError() throws Exception {
        steamConfirms(false);

        MvcResult result = mvc.perform(callback(STEAM_ID)).andExpect(status().isFound()).andReturn();

        Map<String, String> params = redirectParams(result);
        assertThat(params).containsEntry("error", "login_failed").doesNotContainKey("code");
        assertThat(params.get("state")).isEqualTo(STATE);
        assertThat(count("app_user")).isZero();
        assertThat(count("sync_job")).isZero();
    }

    @Test
    void aCallbackWithoutOpenIdParametersIsAnErrorNotACrash() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/auth/steam/callback")
                        .param("state", STATE).param("redirect_uri", REDIRECT))
                .andExpect(status().isFound())
                .andReturn();

        assertThat(redirectParams(result)).containsEntry("error", "login_failed");
        steam.verify(0, postRequestedFor(urlPathEqualTo("/openid/login")));
    }

    @Test
    void aCallbackWithAnUntrustedRedirectIsNotFollowedAndNeverReachesSteam() throws Exception {
        mvc.perform(get("/api/v1/auth/steam/callback")
                        .param("state", STATE).param("redirect_uri", "https://evil.com/steal")
                        .param("openid.mode", "id_res"))
                .andExpect(status().isBadRequest())
                .andExpect(header().doesNotExist("Location"));

        steam.verify(0, postRequestedFor(urlPathEqualTo("/openid/login")));
    }

    @Test
    void aReplayedCallbackWithATamperedStateIsRejected() throws Exception {
        steamConfirms(true);
        // El atacante cambia el state pero conserva el return_to firmado por Steam.
        MvcResult result = mvc.perform(callback(STEAM_ID, "estado-del-atacante-123456"))
                .andExpect(status().isFound())
                .andReturn();

        assertThat(redirectParams(result)).containsEntry("error", "login_failed");
        assertThat(count("app_user")).isZero();
    }

    // --- /token ---

    @Test
    void theCodeIsExchangedForTokensThatOpenTheApi() throws Exception {
        JsonNode tokens = login();

        assertThat(tokens.get("tokenType").asText()).isEqualTo("Bearer");
        assertThat(tokens.get("refreshToken").asText()).isNotBlank();
        mvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + tokens.get("accessToken").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accounts[0].externalId").value(STEAM_ID))
                .andExpect(jsonPath("$.accounts[0].provider").value("STEAM"));
    }

    @Test
    void aCodeCannotBeUsedTwice() throws Exception {
        String code = exchangeForCode();
        String body = json.writeValueAsString(Map.of("code", code, "state", STATE));

        mvc.perform(post("/api/v1/auth/token").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/auth/token").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aStolenCodeIsUselessWithoutTheOriginalState() throws Exception {
        String code = exchangeForCode();

        mvc.perform(post("/api/v1/auth/token").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("code", code, "state", "otro-estado-1234567890"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenRequestWithMissingFieldsIsABadRequestNotAServerError() throws Exception {
        mvc.perform(post("/api/v1/auth/token").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/auth/token").contentType(MediaType.APPLICATION_JSON).content("no es json"))
                .andExpect(status().isBadRequest());
    }

    // --- /refresh y /logout ---

    @Test
    void refreshGivesNewTokensAndTheOldRefreshTokenStopsWorking() throws Exception {
        JsonNode first = login();
        String refresh = first.get("refreshToken").asText();

        MvcResult renewed = mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("refreshToken", refresh))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        assertThat(json.readTree(renewed.getResponse().getContentAsString()).get("refreshToken").asText())
                .isNotEqualTo(refresh);

        mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("refreshToken", refresh))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesTheRefreshToken() throws Exception {
        String refresh = login().get("refreshToken").asText();
        String body = json.writeValueAsString(Map.of("refreshToken", refresh));

        mvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
