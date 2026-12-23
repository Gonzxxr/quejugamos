package com.gonza.quejugamos.alerting;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class AlertServiceTest extends IntegrationTestBase {

    @RegisterExtension
    static WireMockExtension ntfy = WireMockExtension.newInstance().build();

    @TempDir
    Path dir;

    @Autowired
    JdbcClient jdbcClient;

    Path marker;

    @BeforeEach
    void setUp() throws IOException {
        marker = Files.createFile(dir.resolve("ultimo-en-drive"));
        respond(200);
    }

    private static void respond(int status) {
        ntfy.stubFor(post(urlEqualTo("/")).willReturn(aResponse().withStatus(status)));
    }

    /** Uno nuevo por revision: lo ya avisado tiene que sobrevivir a un reinicio del worker. */
    private void check(String topic) {
        AlertProperties p = new AlertProperties(ntfy.baseUrl(), topic, Duration.ofMinutes(15), marker.toString(),
                Duration.ofHours(26), Duration.ofMinutes(25));
        new AlertService(new ProblemFinder(jdbcClient, p, Clock.systemUTC()), new NtfyClient(p), redis, p).check();
    }

    private void check() {
        check("canal");
    }

    private static void assertSent(int times, String title) {
        ntfy.verify(times, postRequestedFor(urlEqualTo("/"))
                .withRequestBody(matchingJsonPath("$[?(@.topic == 'canal' && @.title == '" + title + "')]")));
    }

    private static void assertTotal(int times) {
        ntfy.verify(times, postRequestedFor(urlEqualTo("/")));
    }

    private void job(String type, long subject, String status, int priority, String age, String error) {
        jdbc.update("INSERT INTO sync_job (type, subject_id, status, priority, last_error, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, now() - ?::interval, now() - ?::interval)",
                type, subject, status, priority, error, age, age);
    }

    @Test
    void withoutProblemsItSendsNothingAndLeavesASignOfLife() {
        check();

        assertTotal(0);
        assertThat(redis.getExpire(AlertService.ALIVE_KEY)).isBetween(1L, 1500L);
    }

    @Test
    void aProblemIsSentOnceAndAgainWhenItIsSolved() {
        job("CATALOG_SEED", 2, "FAILED", 5, "2 hours", "SteamSpy respondio HTTP 500");
        job("CATALOG_SEED", 3, "FAILED", 5, "1 hour", "SteamSpy respondio HTTP 503");

        check();
        check();

        assertTotal(1);
        ntfy.verify(postRequestedFor(urlEqualTo("/")).withRequestBody(
                matchingJsonPath("$[?(@.message == '2 sin resolver. Ultimo error: SteamSpy respondio HTTP 503')]")));

        job("CATALOG_SEED", 2, "DONE", 5, "1 minute", null);
        job("CATALOG_SEED", 3, "DONE", 5, "1 minute", null);
        check();
        check();

        assertSent(1, "Resuelto: Trabajos fallidos: CATALOG_SEED");
        assertTotal(2);
    }

    @Test
    void aFailedJobThatIsBackInTheQueueIsStillAProblem() {
        job("CATALOG_SEED", 2, "FAILED", 5, "1 day", "caido");
        job("CATALOG_SEED", 2, "PENDING", 5, "1 minute", null);

        check();

        assertSent(1, "Trabajos fallidos: CATALOG_SEED");
    }

    @Test
    void ifTheMessageCannotBeDeliveredItTriesAgainNextTime() {
        job("GAME_TAGS", 2, "FAILED", 5, "1 hour", "x");
        respond(500);
        check();
        respond(200);

        check();
        check();

        assertTotal(2);
    }

    @Test
    void aLibraryThatSomeoneIsWaitingForIsAProblem() {
        long firstTime = createSteamAccount(createUser("nuevo"), "76561198000000001");
        job("LIBRARY_SYNC", firstTime, "PENDING", 5, "16 minutes", null);

        check();

        assertSent(1, "Bibliotecas demoradas");
    }

    @Test
    void aRecentLibraryOrABackgroundRefreshIsNot() {
        long firstTime = createSteamAccount(createUser("nuevo"), "76561198000000001");
        job("LIBRARY_SYNC", firstTime, "PENDING", 1, "5 minutes", null);
        long known = createSteamAccount(createUser("viejo"), "76561198000000002");
        jdbc.update("UPDATE linked_account SET last_synced_at = now() WHERE id = ?", known);
        job("LIBRARY_SYNC", known, "PENDING", 5, "3 hours", null);

        check();

        assertTotal(0);
    }

    @Test
    void anOldOrMissingBackupIsAProblem() throws IOException {
        Files.setLastModifiedTime(marker, FileTime.from(Instant.now().minus(Duration.ofHours(27))));
        check();
        assertSent(1, "Backup atrasado");

        Files.delete(marker);
        check();
        assertTotal(1);
    }

    @Test
    void withoutATopicNothingIsSent() {
        job("GAME_TAGS", 2, "FAILED", 5, "1 hour", "x");

        check("");

        assertTotal(0);
        assertThat(redis.hasKey(AlertService.ALIVE_KEY)).isTrue();
    }

    @Test
    void theErrorNeverCarriesAddressesOrSteamIds() {
        assertThat(ProblemFinder.clean("I/O error on GET request for \"https://api.steam.com/?key=ABC&id=1\": 76561198000000001"))
                .doesNotContain("ABC").doesNotContain("7656").contains("[direccion]").contains("[numero]");
        assertThat(ProblemFinder.clean("x".repeat(500))).hasSizeLessThan(170);
        assertThat(ProblemFinder.clean(null)).isEqualTo("sin detalle");
    }
}
