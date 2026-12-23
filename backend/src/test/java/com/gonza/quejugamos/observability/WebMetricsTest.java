package com.gonza.quejugamos.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gonza.quejugamos.auth.TokenService;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Lo que lee Prometheus de la API, pedido por HTTP como lo pide el (D-45). */
@ActiveProfiles("web")
@AutoConfigureMockMvc
@AutoConfigureObservability(tracing = false)
@TestPropertySource(properties = "quejugamos.metrics.port=0")
class WebMetricsTest extends IntegrationTestBase {

    private static final String STEAM_ID = "76561198000000438";

    @Autowired
    MockMvc mvc;

    @Autowired
    TokenService tokens;

    @Autowired
    MetricsServer server;

    String bearer;

    @BeforeEach
    void setUpUser() {
        long userId = createUser("nombre-privado");
        createSteamAccount(userId, STEAM_ID);
        bearer = "Bearer " + tokens.issue(userId).accessToken();
    }

    private HttpResponse<String> request(String method, String path) throws Exception {
        URI uri = URI.create("http://127.0.0.1:" + server.address().getPort() + path);
        return HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(uri).method(method, HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private String scrape() throws Exception {
        HttpResponse<String> response = request("GET", "/metrics");
        assertThat(response.statusCode()).isEqualTo(200);
        return response.body();
    }

    @Test
    void listensOnlyOnThisMachine() {
        assertThat(server.address().getAddress().isLoopbackAddress()).isTrue();
    }

    @Test
    void theApiPortNeverServesTheMetrics() throws Exception {
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/prometheus").header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/actuator/metrics").header("Authorization", bearer)).andExpect(status().isNotFound());
    }

    @Test
    void healthStaysOnTheApiPort() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void onlyAnswersReadsOfTheMetricsPath() throws Exception {
        assertThat(request("POST", "/metrics").statusCode()).isEqualTo(404);
        assertThat(request("GET", "/metrics/otra").statusCode()).isEqualTo(404);
        assertThat(request("GET", "/").statusCode()).isEqualTo(404);
    }

    @Test
    void measuresRequestsAndRecommendationStagesWithBuckets() throws Exception {
        mvc.perform(get("/api/v1/me/recommendations").header("Authorization", bearer)).andExpect(status().isOk());

        String metrics = scrape();

        assertThat(metrics.lines()).anyMatch(l -> l.startsWith("http_server_requests_seconds_bucket")
                && l.contains("uri=\"/api/v1/me/recommendations\"") && l.contains("le=\"0.2\""));
        assertThat(metrics.lines()).anyMatch(l -> l.startsWith("quejugamos_recommendation_stage_seconds_count")
                && l.contains("stage=\"motor\"") && l.contains("mode=\"solo\""));
        assertThat(metrics).contains("jvm_memory_used_bytes", "hikaricp_connections_active");
        assertThat(metrics).doesNotContain("spring_security");
    }

    @Test
    void doesNotLeakPeopleOrTypedAddresses() throws Exception {
        mvc.perform(get("/api/v1/me").header("Authorization", bearer)).andExpect(status().isOk());
        mvc.perform(get("/no-existe/" + STEAM_ID).header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/unirme/CODIGO9"));

        assertThat(scrape()).contains("http_server_requests").doesNotContain(STEAM_ID, "nombre-privado", "CODIGO9");
    }
}
