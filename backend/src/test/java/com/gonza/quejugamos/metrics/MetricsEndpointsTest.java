package com.gonza.quejugamos.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gonza.quejugamos.auth.TokenService;
import com.gonza.quejugamos.support.CatalogSeeder;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@AutoConfigureMockMvc
@TestPropertySource(properties = "quejugamos.admin.steam-ids=76561198000000001")
class MetricsEndpointsTest extends IntegrationTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    TokenService tokens;

    @Autowired
    MetricsService metrics;

    @Autowired
    AcceptanceService acceptances;

    CatalogSeeder seed;
    long gonza;
    long juan;
    long pedro;

    @BeforeEach
    void setUp() {
        seed = new CatalogSeeder(jdbc);
        gonza = createUser("Gonza");
        createSteamAccount(gonza, "76561198000000001");
        juan = createUser("Juan");
        createSteamAccount(juan, "76561198000000002");
        pedro = createUser("Pedro");
        createSteamAccount(pedro, "76561198000000003");
    }

    private String bearer(long user) {
        return "Bearer " + tokens.issue(user).accessToken();
    }

    /** Una recomendacion (solo o de grupo) con estos juegos, hecha a estos usuarios. */
    private long recommendation(long requestedBy, long[] members, long... games) {
        long rec = jdbc.queryForObject("INSERT INTO recommendation (requested_by, mode) VALUES (?, ?) RETURNING id", Long.class,
                requestedBy, members.length > 1 ? "GROUP" : "SOLO");
        for (long m : members) {
            jdbc.update("INSERT INTO recommendation_member (recommendation_id, user_id) VALUES (?, ?)", rec, m);
        }
        for (int i = 0; i < games.length; i++) {
            jdbc.update("INSERT INTO recommendation_item (recommendation_id, rank, game_id, score, reasons) VALUES (?, ?, ?, 0.5, '[]')",
                    rec, i + 1, games[i]);
        }
        return rec;
    }

    private ResultActions open(long user, long rec, long game) throws Exception {
        return mvc.perform(post("/api/v1/me/recommendations/" + rec + "/open").header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"gameId\": " + game + "}"));
    }

    private void acceptedDaysAgo(long user, long game, int days) {
        jdbc.update("UPDATE game_acceptance SET accepted_at = now() - make_interval(days => ?) WHERE user_id = ? AND game_id = ?", days, user, game);
    }

    private void played(long user, long game, int daysAgo, int minutes) {
        jdbc.update("""
                INSERT INTO playtime_snapshot (user_id, game_id, taken_on, playtime_minutes) VALUES (?, ?, ?, ?)
                ON CONFLICT DO NOTHING
                """, user, game, LocalDate.now(ZoneOffset.UTC).minusDays(daysAgo), minutes);
    }

    @Test
    void openingAGameCountsAsChosenAndOnlyForWhoWasRecommendedIt() throws Exception {
        long game = seed.game("Brotato", false, "coop", "Action");
        long rec = recommendation(gonza, new long[] {gonza}, game);

        open(gonza, rec, game).andExpect(status().isNoContent());
        open(pedro, rec, game).andExpect(status().isNotFound());
        long other = seed.game("Otro", false, "coop", "Action");
        open(gonza, rec, other).andExpect(status().isBadRequest());

        assertThat(jdbc.queryForObject("SELECT kind FROM game_acceptance WHERE user_id = ?", String.class, gonza)).isEqualTo("OPENED");
    }

    @Test
    void openingSeveralCountsThemAllAndOpeningTheSameAgainCountsOnce() throws Exception {
        long a = seed.game("A", false, "coop", "Action");
        long b = seed.game("B", false, "coop", "Action");
        long rec1 = recommendation(gonza, new long[] {gonza}, a, b);
        long rec2 = recommendation(gonza, new long[] {gonza}, a);

        open(gonza, rec1, a);
        open(gonza, rec1, b);
        open(gonza, rec2, a);

        assertThat(metrics.cases()).extracting(MetricCase::gameName).containsExactlyInAnyOrder("A", "B");
    }

    @Test
    void reachingTwoHoursWithinFourteenDaysIsASuccessAndLaterIsNot() throws Exception {
        long fast = seed.game("Rapido", false, "coop", "Action");
        long late = seed.game("Tarde", false, "coop", "Action");
        long never = seed.game("Nunca", false, "coop", "Action");
        long rec = recommendation(gonza, new long[] {gonza}, fast, late, never);
        open(gonza, rec, fast);
        open(gonza, rec, late);
        open(gonza, rec, never);
        acceptedDaysAgo(gonza, fast, 20);
        acceptedDaysAgo(gonza, late, 20);
        acceptedDaysAgo(gonza, never, 20);
        played(gonza, fast, 18, 90);   // tenia 90 minutos...
        played(gonza, fast, 17, 130);  // ...y paso las 2 horas al tercer dia
        played(gonza, late, 3, 300);   // paso las 2 horas el dia 17: fuera de la ventana

        MetricsReport r = metrics.report();

        assertThat(r.overall()).isEqualTo(new MetricsReport.Tally(1, 2, 0, 1 / 3.0));
    }

    @Test
    void aGameYouAlreadyPlayedOnlyCountsTheHoursAfterChoosingIt() throws Exception {
        long classic = seed.game("Clasico", false, "coop", "Action");
        seed.owns(gonza, classic, 10); // ya tenia 600 minutos
        long rec = recommendation(gonza, new long[] {gonza}, classic);
        open(gonza, rec, classic);
        acceptedDaysAgo(gonza, classic, 20);

        played(gonza, classic, 19, 700); // 100 minutos mas: no llega
        assertThat(metrics.report().overall().reached()).isZero();

        played(gonza, classic, 18, 760); // 160 minutos desde que lo eligio: llega
        MetricsReport r = metrics.report();
        assertThat(r.overall().reached()).isEqualTo(1);
        assertThat(metrics.recentSuccesses(10)).extracting(MetricsService.Success::gameId).containsExactly(classic);
    }

    @Test
    void choosingInAGroupCountsForEveryMember() throws Exception {
        long game = seed.game("Coop", false, "coop", "Action");
        long rec = recommendation(gonza, new long[] {gonza, juan, pedro}, game);

        acceptances.chosenByGroup(rec, game);

        assertThat(metrics.cases()).extracting(MetricCase::userName).containsExactlyInAnyOrder("Gonza", "Juan", "Pedro");
        assertThat(metrics.cases()).allMatch(MetricCase::chosen);
        assertThat(metrics.report().groups().pending()).isEqualTo(1);
    }

    @Test
    void theDailyFollowUpOnlyLooksAtOpenCasesNotSyncedToday() throws Exception {
        long game = seed.game("Coop", false, "coop", "Action");
        long recG = recommendation(gonza, new long[] {gonza}, game);
        long recJ = recommendation(juan, new long[] {juan}, game);
        long recP = recommendation(pedro, new long[] {pedro}, game);
        open(gonza, recG, game);
        open(juan, recJ, game);
        open(pedro, recP, game);
        acceptedDaysAgo(pedro, game, 30); // caso viejo, ya cerrado
        jdbc.update("UPDATE linked_account SET last_synced_at = now() - interval '2 hours', last_attempted_at = now() - interval '2 hours' WHERE user_id = ?", juan);

        assertThat(metrics.accountsToFollowUp()).containsExactly(
                jdbc.queryForObject("SELECT id FROM linked_account WHERE user_id = ?", Long.class, gonza));
    }

    @Test
    void theDailyFollowUpDoesNotRetryAPrivateProfileAttemptedToday() throws Exception {
        long game = seed.game("Coop", false, "coop", "Action");
        long recJ = recommendation(juan, new long[] {juan}, game);
        open(juan, recJ, game);
        jdbc.update("""
                UPDATE linked_account SET last_synced_at = NULL, last_attempted_at = now() - interval '2 hours'
                WHERE user_id = ?""", juan);

        assertThat(metrics.accountsToFollowUp()).isEmpty();
    }

    @Test
    void theReportCountsInvitesAndWhoBroughtMostPeople() throws Exception {
        long room = jdbc.queryForObject("INSERT INTO room (owner_id, code, expires_at) VALUES (?, 'ABC234', now() + interval '1 day') RETURNING id",
                Long.class, gonza);
        jdbc.update("INSERT INTO room_member (room_id, user_id) VALUES (?, ?)", room, gonza);
        jdbc.update("INSERT INTO room_member (room_id, user_id, invited_by) VALUES (?, ?, ?), (?, ?, ?)", room, juan, gonza, room, pedro, juan);
        jdbc.update("UPDATE app_user SET referred_by = ? WHERE id = ?", gonza, juan);
        jdbc.update("INSERT INTO room_invite (room_id, from_user, to_user, status) VALUES (?, ?, ?, 'ACCEPTED'), (?, ?, ?, 'DECLINED')",
                room, gonza, juan, room, juan, pedro);

        mvc.perform(get("/api/v1/admin/metrics").header("Authorization", bearer(gonza)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invites.joinsByInvite").value(2))
                .andExpect(jsonPath("$.invites.broughtIn").value(1))
                .andExpect(jsonPath("$.invites.sent").value(2))
                .andExpect(jsonPath("$.invites.accepted").value(1))
                .andExpect(jsonPath("$.invites.declined").value(1))
                .andExpect(jsonPath("$.invites.topInviters[0].displayName").value("Gonza"))
                .andExpect(jsonPath("$.invites.topInviters[0].broughtIn").value(1))
                .andExpect(jsonPath("$.invites.topInviters[1].displayName").value("Juan"))
                .andExpect(jsonPath("$.invites.topInviters[1].joins").value(1));
    }

    @Test
    void onlyAdminsSeeTheMetricsAndOthersGetANotFound() throws Exception {
        mvc.perform(get("/api/v1/admin/metrics").header("Authorization", bearer(juan))).andExpect(status().isNotFound());

        mvc.perform(get("/api/v1/admin/metrics").header("Authorization", bearer(gonza)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.windowDays").value(14))
                .andExpect(jsonPath("$.thresholdMinutes").value(120));
        mvc.perform(get("/api/v1/me").header("Authorization", bearer(gonza))).andExpect(jsonPath("$.admin").value(true));
        mvc.perform(get("/api/v1/me").header("Authorization", bearer(juan))).andExpect(jsonPath("$.admin").value(false));
    }
}
