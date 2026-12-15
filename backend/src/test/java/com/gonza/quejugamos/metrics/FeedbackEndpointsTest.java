package com.gonza.quejugamos.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gonza.quejugamos.auth.TokenService;
import com.gonza.quejugamos.metrics.Feedback.Answer;
import com.gonza.quejugamos.support.CatalogSeeder;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** "¿Les gustó?" (D-26) de punta a punta, con la metrica real calculada en Postgres. */
@AutoConfigureMockMvc
class FeedbackEndpointsTest extends IntegrationTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    TokenService tokens;

    @Autowired
    MetricsService metrics;

    CatalogSeeder seed;
    long gonza;
    long juan;

    @BeforeEach
    void setUp() {
        seed = new CatalogSeeder(jdbc);
        gonza = createUser("Gonza");
        createSteamAccount(gonza, "76561198000000001");
        juan = createUser("Juan");
        createSteamAccount(juan, "76561198000000002");
    }

    private String bearer(long user) {
        return "Bearer " + tokens.issue(user).accessToken();
    }

    /** Un juego que la persona abrio en Steam desde una recomendacion hace tantos dias. */
    private long openedDaysAgo(long user, String name, int days) {
        long game = seed.game(name, false, "coop", "Action");
        long rec = jdbc.queryForObject("INSERT INTO recommendation (requested_by, mode) VALUES (?, 'SOLO') RETURNING id", Long.class, user);
        jdbc.update("INSERT INTO recommendation_member (recommendation_id, user_id) VALUES (?, ?)", rec, user);
        jdbc.update("INSERT INTO recommendation_item (recommendation_id, rank, game_id, score, reasons) VALUES (?, 1, ?, 0.5, '[]')", rec, game);
        jdbc.update("""
                INSERT INTO game_acceptance (recommendation_id, game_id, user_id, kind, accepted_at, baseline_minutes)
                VALUES (?, ?, ?, 'OPENED', now() - make_interval(days => ?), 0)
                """, rec, game, user, days);
        return game;
    }

    /** Lo jugo: la foto de horas de ese dia, y la biblioteca al dia. */
    private void played(long user, long game, int daysAgo, int minutes) {
        jdbc.update("INSERT INTO playtime_snapshot (user_id, game_id, taken_on, playtime_minutes) VALUES (?, ?, ?, ?)",
                user, game, LocalDate.now(ZoneOffset.UTC).minusDays(daysAgo), minutes);
        jdbc.update("""
                INSERT INTO library_entry (user_id, game_id, playtime_minutes) VALUES (?, ?, ?)
                ON CONFLICT (user_id, game_id) DO UPDATE SET playtime_minutes = EXCLUDED.playtime_minutes
                """, user, game, minutes);
    }

    private ResultActions pending(long user) throws Exception {
        return mvc.perform(get("/api/v1/me/feedback/pending").header("Authorization", bearer(user)));
    }

    private ResultActions answer(long user, long game, String answer) throws Exception {
        return mvc.perform(post("/api/v1/me/feedback").header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"gameId\": " + game + ", \"answer\": \"" + answer + "\"}"));
    }

    private ResultActions snooze(long user, long game) throws Exception {
        return mvc.perform(post("/api/v1/me/feedback/snooze").header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"gameId\": " + game + "}"));
    }

    @Test
    void whileTheCaseIsStillOpenNothingIsAsked() throws Exception {
        openedDaysAgo(gonza, "Recien", 3);
        pending(gonza).andExpect(status().isNoContent());
    }

    @Test
    void ifItReachedTwoHoursItAsksIfTheyLikedIt() throws Exception {
        long hades = openedDaysAgo(gonza, "Hades", 5);
        played(gonza, hades, 4, 200);
        pending(gonza).andExpect(status().isOk())
                .andExpect(jsonPath("$.gameId").value(hades))
                .andExpect(jsonPath("$.gameName").value("Hades"))
                .andExpect(jsonPath("$.question").value("LIKED"))
                .andExpect(jsonPath("$.minutesPlayed").value(200));
    }

    @Test
    void ifFourteenDaysPassedWithoutReachingItAsksWhatHappened() throws Exception {
        long game = openedDaysAgo(gonza, "Olvidado", 20);
        played(gonza, game, 18, 30);
        pending(gonza).andExpect(status().isOk())
                .andExpect(jsonPath("$.question").value("WHY_NOT"))
                .andExpect(jsonPath("$.minutesPlayed").value(30));
    }

    @Test
    void answeringClosesItAndASecondAnswerReplacesTheFirst() throws Exception {
        long hades = openedDaysAgo(gonza, "Hades", 5);
        played(gonza, hades, 4, 200);

        answer(gonza, hades, "OK").andExpect(status().isNoContent());
        pending(gonza).andExpect(status().isNoContent());

        answer(gonza, hades, "LOVED").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT answer FROM game_feedback WHERE user_id = ? AND game_id = ?", String.class, gonza, hades))
                .isEqualTo("LOVED");
    }

    @Test
    void theAnswerHasToMatchTheQuestion() throws Exception {
        long game = openedDaysAgo(gonza, "Olvidado", 20);
        answer(gonza, game, "LOVED").andExpect(status().isBadRequest());
        answer(gonza, game, "INVENTADA").andExpect(status().isBadRequest());
        answer(gonza, game, "NO_ONE").andExpect(status().isNoContent());
    }

    @Test
    void preferringNotToSayClosesItForGoodAndIsNotAReason() throws Exception {
        long game = openedDaysAgo(gonza, "Olvidado", 20);
        answer(gonza, game, "DECLINED").andExpect(status().isNoContent());
        pending(gonza).andExpect(status().isNoContent());

        MetricsReport.FeedbackTally tally = metrics.report().feedback();
        assertThat(tally.declined()).isEqualTo(1);
        assertThat(tally.reasons()).isEmpty();
    }

    @Test
    void notNowHidesItForThreeDaysAndAfterTheSecondTimeItStopsAsking() throws Exception {
        long game = openedDaysAgo(gonza, "Olvidado", 20);

        snooze(gonza, game).andExpect(status().isNoContent());
        pending(gonza).andExpect(status().isNoContent());

        // Pasaron los 3 dias: vuelve.
        jdbc.update("UPDATE game_feedback SET snoozed_until = now() - interval '1 minute' WHERE user_id = ?", gonza);
        pending(gonza).andExpect(jsonPath("$.gameId").value(game));

        // Segundo "Ahora no": no se pregunta mas, aunque pase el plazo.
        snooze(gonza, game).andExpect(status().isNoContent());
        jdbc.update("UPDATE game_feedback SET snoozed_until = now() - interval '1 minute' WHERE user_id = ?", gonza);
        pending(gonza).andExpect(status().isNoContent());
    }

    @Test
    void onlyYourOwnClosedCases() throws Exception {
        long mine = openedDaysAgo(gonza, "Mio", 20);
        long open = openedDaysAgo(gonza, "En curso", 2);
        long never = seed.game("Nunca elegido", false, "coop", "Action");

        answer(juan, mine, "NO_ONE").andExpect(status().isNotFound());
        snooze(juan, mine).andExpect(status().isNotFound());
        answer(gonza, never, "NO_ONE").andExpect(status().isNotFound());
        answer(gonza, open, "NO_ONE").andExpect(status().isBadRequest());
        pending(juan).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/me/feedback/pending")).andExpect(status().isUnauthorized());
    }

    @Test
    void theMostRecentlyClosedComesFirstAndOldOnesAreNotAsked() throws Exception {
        long older = openedDaysAgo(gonza, "Viejo", 25);   // cerro hace 11 dias
        long newer = openedDaysAgo(gonza, "Nuevo", 16);   // cerro hace 2 dias
        openedDaysAgo(gonza, "Antiguo", 60);              // cerro hace 46 dias: ya no se pregunta

        pending(gonza).andExpect(jsonPath("$.gameId").value(newer));
        answer(gonza, newer, "CHANGED_MIND");
        pending(gonza).andExpect(jsonPath("$.gameId").value(older));
        answer(gonza, older, "TOO_EXPENSIVE");
        pending(gonza).andExpect(status().isNoContent());
    }

    @Test
    void notForMeIsNotASuccessForTheCollaborativeBoost() throws Exception {
        long liked = openedDaysAgo(gonza, "Le gusto", 5);
        played(gonza, liked, 4, 200);
        long disliked = openedDaysAgo(gonza, "No le gusto", 5);
        played(gonza, disliked, 4, 200);

        answer(gonza, liked, "LOVED");
        answer(gonza, disliked, "NOT_FOR_ME");

        assertThat(metrics.recentSuccesses(10)).extracting(MetricsService.Success::gameId).containsExactly(liked);
    }

    @Test
    void theMetricsReportCountsTheAnswers() throws Exception {
        for (String a : new String[] {"LOVED", "LOVED", "OK", "NOT_FOR_ME"}) {
            long g = openedDaysAgo(gonza, "Jugado " + a + System.nanoTime(), 5);
            played(gonza, g, 4, 200);
            answer(gonza, g, a);
        }
        for (String a : new String[] {"NO_ONE", "NO_ONE", "TOO_EXPENSIVE", "DECLINED"}) {
            answer(gonza, openedDaysAgo(gonza, "No jugado " + a + System.nanoTime(), 20), a);
        }

        MetricsReport.FeedbackTally t = metrics.report().feedback();
        assertThat(t.loved()).isEqualTo(2);
        assertThat(t.ok()).isEqualTo(1);
        assertThat(t.notForMe()).isEqualTo(1);
        assertThat(t.declined()).isEqualTo(1);
        assertThat(t.reasons()).extracting(MetricsReport.FeedbackTally.Reason::answer)
                .containsExactly(Answer.NO_ONE, Answer.TOO_EXPENSIVE);
        assertThat(t.reasons().get(0).count()).isEqualTo(2);
    }
}
