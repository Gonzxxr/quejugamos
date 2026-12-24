package com.gonza.quejugamos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gonza.quejugamos.auth.TokenService;
import com.gonza.quejugamos.support.IntegrationTestBase;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class MeEndpointsTest extends IntegrationTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    TokenService tokens;

    long userId;
    long accountId;
    String bearer;

    @BeforeEach
    void setUpUser() {
        userId = createUser("gonza");
        accountId = createSteamAccount(userId, "76561198000000438");
        bearer = "Bearer " + tokens.issue(userId).accessToken();
    }

    private String jwt(String secret, String issuer, String subject, Instant issuedAt, Instant expiresAt) {
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer).subject(subject).issuedAt(issuedAt).expiresAt(expiresAt).build();
        return "Bearer " + encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private void addGame(long user, String name, int minutes) {
        long game = jdbc.queryForObject("INSERT INTO game (name) VALUES (?) RETURNING id", Long.class, name);
        jdbc.update("INSERT INTO library_entry (user_id, game_id, playtime_minutes) VALUES (?, ?, ?)", user, game, minutes);
    }

    // --- autenticacion ---

    @Test
    void everyEndpointRequiresAToken() throws Exception {
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me/library")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/me/library/sync")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/cualquier-otra-cosa")).andExpect(status().isUnauthorized());
    }

    @Test
    void healthIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void garbageTokensAreRejected() throws Exception {
        mvc.perform(get("/api/v1/me").header("Authorization", "Bearer basura")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").header("Authorization", "Basic dXNlcjpwYXNz")).andExpect(status().isUnauthorized());
    }

    @Test
    void anExpiredTokenIsRejected() throws Exception {
        String expired = jwt(JWT_SECRET, "quejugamos", String.valueOf(userId),
                Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600));

        mvc.perform(get("/api/v1/me").header("Authorization", expired)).andExpect(status().isUnauthorized());
    }

    @Test
    void aTokenSignedWithAnotherKeyIsRejected() throws Exception {
        String forged = jwt("otro-secreto-otro-secreto-otro-secreto-0123", "quejugamos", String.valueOf(userId),
                Instant.now(), Instant.now().plusSeconds(600));

        mvc.perform(get("/api/v1/me").header("Authorization", forged)).andExpect(status().isUnauthorized());
    }

    @Test
    void aTokenFromAnotherIssuerIsRejected() throws Exception {
        String other = jwt(JWT_SECRET, "otro-servicio", String.valueOf(userId),
                Instant.now(), Instant.now().plusSeconds(600));

        mvc.perform(get("/api/v1/me").header("Authorization", other)).andExpect(status().isUnauthorized());
    }

    @Test
    void anUnsignedTokenWithAlgNoneIsRejected() throws Exception {
        // {"alg":"none"} . {"sub":"<id>","iss":"quejugamos","exp":9999999999} .
        String header = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes());
        String body = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"sub\":\"" + userId + "\",\"iss\":\"quejugamos\",\"exp\":9999999999}").getBytes());

        mvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + header + "." + body + "."))
                .andExpect(status().isUnauthorized());
    }

    // --- /me ---

    @Test
    void meReturnsTheUserAndTheirLinkedAccounts() throws Exception {
        mvc.perform(get("/api/v1/me").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.displayName").value("gonza"))
                .andExpect(jsonPath("$.accounts[0].provider").value("STEAM"))
                .andExpect(jsonPath("$.accounts[0].externalId").value("76561198000000438"))
                .andExpect(jsonPath("$.accounts[0].profileVisibility").value("UNKNOWN"))
                .andExpect(jsonPath("$.accounts[0].syncStatus").value("NEVER"));
    }

    @Test
    void meIncludesTheSteamAvatarOnceItIsKnown() throws Exception {
        mvc.perform(get("/api/v1/me").header("Authorization", bearer))
                .andExpect(jsonPath("$.avatarUrl").value(org.hamcrest.Matchers.nullValue()));

        jdbc.update("UPDATE app_user SET avatar_url = 'https://avatars.steamstatic.com/abc_full.jpg' WHERE id = ?", userId);

        mvc.perform(get("/api/v1/me").header("Authorization", bearer))
                .andExpect(jsonPath("$.avatarUrl").value("https://avatars.steamstatic.com/abc_full.jpg"));
    }

    @Test
    void aValidTokenForAUserThatNoLongerExistsIsRejected() throws Exception {
        String ghost = jwt(JWT_SECRET, "quejugamos", "999999", Instant.now(), Instant.now().plusSeconds(600));

        mvc.perform(get("/api/v1/me").header("Authorization", ghost)).andExpect(status().isUnauthorized());
    }

    // --- /me/library ---

    @Test
    void libraryIsOrderedByMostPlayedAndOnlyShowsMyGames() throws Exception {
        long other = createUser("amigo");
        addGame(userId, "Poco", 10);
        addGame(userId, "Mucho", 5000);
        addGame(other, "Del amigo", 99999);

        mvc.perform(get("/api/v1/me/library").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Mucho"))
                .andExpect(jsonPath("$[0].playtimeMinutes").value(5000))
                .andExpect(jsonPath("$[1].name").value("Poco"));
    }

    @Test
    void libraryItemsCarryTheirCover() throws Exception {
        addGame(userId, "Con portada", 100);
        jdbc.update("UPDATE game SET cover_url = 'https://shared.akamai.steamstatic.com/x/header.jpg' WHERE name = 'Con portada'");
        addGame(userId, "Sin portada", 10);

        mvc.perform(get("/api/v1/me/library").header("Authorization", bearer))
                .andExpect(jsonPath("$[0].coverUrl").value("https://shared.akamai.steamstatic.com/x/header.jpg"))
                .andExpect(jsonPath("$[1].coverUrl").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void anEmptyLibraryIsAnEmptyList() throws Exception {
        mvc.perform(get("/api/v1/me/library").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // --- /me/library/sync ---

    @Test
    void requestingASyncQueuesAnInteractiveJob() throws Exception {
        mvc.perform(post("/api/v1/me/library/sync").header("Authorization", bearer))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"));

        assertThat(jdbc.queryForObject("SELECT subject_id || ':' || priority FROM sync_job", String.class))
                .isEqualTo(accountId + ":1");
    }

    @Test
    void requestingTwiceDoesNotQueueTwice() throws Exception {
        mvc.perform(post("/api/v1/me/library/sync").header("Authorization", bearer)).andExpect(status().isAccepted());

        mvc.perform(post("/api/v1/me/library/sync").header("Authorization", bearer))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("ALREADY_QUEUED"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM sync_job", Integer.class)).isEqualTo(1);
    }

    @Test
    void aRecentlySyncedAccountMustWaitForTheCooldown() throws Exception {
        jdbc.update("UPDATE linked_account SET last_synced_at = now() - interval '1 hour'");

        mvc.perform(post("/api/v1/me/library/sync").header("Authorization", bearer))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value("COOLDOWN"))
                .andExpect(jsonPath("$.nextSyncAt").isNotEmpty())
                .andExpect(header().exists("Retry-After"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM sync_job", Integer.class)).isZero();
    }

    @Test
    void afterTheCooldownASyncCanBeRequestedAgain() throws Exception {
        jdbc.update("UPDATE linked_account SET last_synced_at = now() - interval '7 hours'");

        mvc.perform(post("/api/v1/me/library/sync").header("Authorization", bearer))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"));
    }

    @Test
    void aSyncThatFoundTheProfilePrivateDoesNotStartTheLongCooldown() throws Exception {
        // El amigo tenia el perfil privado, apreto sincronizar, lo puso publico y quiso volver a probar.
        jdbc.update("""
                UPDATE linked_account SET profile_visibility = 'PRIVATE', sync_status = 'PRIVATE_PROFILE',
                       last_synced_at = NULL, last_attempted_at = now() - interval '2 minutes'
                """);

        mvc.perform(post("/api/v1/me/library/sync").header("Authorization", bearer))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"));
    }

    @Test
    void aPrivateProfileCanRetryOnlyAfterAShortWait() throws Exception {
        jdbc.update("""
                UPDATE linked_account SET profile_visibility = 'PRIVATE', sync_status = 'PRIVATE_PROFILE',
                       last_synced_at = NULL, last_attempted_at = now() - interval '10 seconds'
                """);

        mvc.perform(post("/api/v1/me/library/sync").header("Authorization", bearer))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value("COOLDOWN"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM sync_job", Integer.class)).isZero();
    }

    private org.springframework.test.web.servlet.ResultActions progress() throws Exception {
        return mvc.perform(get("/api/v1/me/library/sync").header("Authorization", bearer)).andExpect(status().isOk());
    }

    @Test
    void whileWaitingItSaysHowManyLibrariesGoFirst() throws Exception {
        // Dos personas antes, un refresco de fondo (sale despues) y otro tipo de trabajo (no cuenta).
        jdbc.update("""
                INSERT INTO sync_job (type, subject_id, priority, created_at) VALUES
                    ('LIBRARY_SYNC', 9001, 1, now() - interval '2 minutes'), ('LIBRARY_SYNC', 9002, 1, now() - interval '1 minute'),
                    ('LIBRARY_SYNC', 9003, 5, now() - interval '3 minutes'), ('PROFILE_SYNC', 9001, 1, now() - interval '3 minutes')
                """);
        mvc.perform(post("/api/v1/me/library/sync").header("Authorization", bearer)).andExpect(status().isAccepted());

        progress().andExpect(jsonPath("$.state").value("QUEUED")).andExpect(jsonPath("$.ahead").value(2));
    }

    @Test
    void theProgressFollowsTheLastSync() throws Exception {
        progress().andExpect(jsonPath("$.state").value("IDLE"));
        jdbc.update("INSERT INTO sync_job (type, subject_id, status) VALUES ('LIBRARY_SYNC', ?, 'FAILED')", accountId);
        progress().andExpect(jsonPath("$.state").value("FAILED"));
        jdbc.update("INSERT INTO sync_job (type, subject_id, status) VALUES ('LIBRARY_SYNC', ?, 'RUNNING')", accountId);
        progress().andExpect(jsonPath("$.state").value("RUNNING"));
        jdbc.update("UPDATE sync_job SET status = 'DONE' WHERE status = 'RUNNING'");
        progress().andExpect(jsonPath("$.state").value("IDLE")).andExpect(jsonPath("$.ahead").value(0));
    }

    @Test
    void aUserWithoutASteamAccountCannotSync() throws Exception {
        long loner = createUser("sin-steam");
        String token = "Bearer " + tokens.issue(loner).accessToken();

        mvc.perform(post("/api/v1/me/library/sync").header("Authorization", token))
                .andExpect(status().isNotFound());
    }

    @Test
    void oneUserCannotTriggerSyncsForAnother() throws Exception {
        long other = createUser("amigo");
        createSteamAccount(other, "76561198000000002");

        mvc.perform(post("/api/v1/me/library/sync").header("Authorization", bearer)).andExpect(status().isAccepted());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM sync_job", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT subject_id FROM sync_job", Long.class)).isEqualTo(accountId);
    }
}
