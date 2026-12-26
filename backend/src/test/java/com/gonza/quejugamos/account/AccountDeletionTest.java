package com.gonza.quejugamos.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gonza.quejugamos.alerting.ProblemFinder;
import com.gonza.quejugamos.auth.TokenResponse;
import com.gonza.quejugamos.auth.TokenService;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class AccountDeletionTest extends IntegrationTestBase {

    /** Inconfundibles: si aparecen en cualquier lado de la base despues de borrar, algo quedo. */
    private static final String NAME = "Zoilo Irrepetible";
    private static final String STEAM_ID = "76561198777777777";
    private static final long ID = 987_654_321L;

    @Autowired
    MockMvc mvc;

    @Autowired
    TokenService tokens;

    long friend;
    long friendAccount;
    long account;
    long game;
    TokenResponse session;

    @BeforeEach
    void people() {
        friend = createUser("Amiga");
        friendAccount = createSteamAccount(friend, "76561198000000002");
        jdbc.update("INSERT INTO app_user (id, display_name) OVERRIDING SYSTEM VALUE VALUES (?, ?)", ID, NAME);
        account = createSteamAccount(ID, STEAM_ID);
        game = jdbc.queryForObject("INSERT INTO game (name) VALUES ('Hades') RETURNING id", Long.class);
        session = tokens.issue(ID);
    }

    private void deleteAccount() throws Exception {
        mvc.perform(delete("/api/v1/me").header("Authorization", "Bearer " + session.accessToken()))
                .andExpect(status().isNoContent());
    }

    private long room(long owner, String code, long... members) {
        long id = jdbc.queryForObject("INSERT INTO room (owner_id, code, expires_at) VALUES (?, ?, now() + interval '1 day') "
                + "RETURNING id", Long.class, owner, code);
        for (long member : members) {
            jdbc.update("INSERT INTO room_member (room_id, user_id, joined_at) VALUES (?, ?, clock_timestamp())", id, member);
        }
        return id;
    }

    /** Una recomendacion de grupo como la guarda la app, con los datos de los dos. */
    private long groupRecommendation(long requestedBy, long room) {
        String reasons = "[\"Tiene lo que mas jugas, como en Hollow Knight, que " + NAME + " jugo 480 horas\"]";
        long id = jdbc.queryForObject("INSERT INTO recommendation (requested_by, room_id, mode, result) "
                        + "VALUES (?, ?, 'GROUP', CAST(? AS jsonb)) RETURNING id", Long.class, requestedBy, room, """
                {"id": 1, "mode": "GROUP", "message": null, "items": [{"gameId": %d, "name": "Hades", "genres": [], "tags": [],
                 "ownedBy": ["%s", "Amiga"], "score": 0.8, "reasons": %s,
                 "players": [{"userId": %d, "displayName": "%s", "score": 0.9}, {"userId": %d, "displayName": "Amiga", "score": 0.7}],
                 "hardware": [{"userId": %d, "fit": "RUNS"}, {"userId": %d, "fit": "NO"}]}]}
                """.formatted(game, NAME, reasons, ID, NAME, friend, ID, friend));
        jdbc.update("INSERT INTO recommendation_member (recommendation_id, user_id) VALUES (?, ?), (?, ?)", id, ID, id, friend);
        jdbc.update("INSERT INTO recommendation_item (recommendation_id, rank, game_id, score, reasons, accepted_at, accepted_by) "
                + "VALUES (?, 1, ?, 0.8, CAST(? AS jsonb), now(), ?)", id, game, reasons, ID);
        jdbc.update("INSERT INTO game_acceptance (recommendation_id, game_id, user_id, kind) VALUES (?, ?, ?, 'CHOSEN'), (?, ?, ?, 'CHOSEN')",
                id, game, ID, id, game, friend);
        return id;
    }

    /** Un poco de todo lo que la app guarda de alguien. */
    private void useEverything() {
        long own = room(ID, "AAAAAA", ID, friend);
        long shared = room(friend, "BBBBBB", friend, ID);
        jdbc.update("UPDATE room_member SET invited_by = ? WHERE room_id = ? AND user_id = ?", ID, own, friend);
        groupRecommendation(ID, own);
        groupRecommendation(friend, shared);
        for (long user : List.of(ID, friend)) {
            jdbc.update("INSERT INTO library_entry (user_id, game_id, playtime_minutes) VALUES (?, ?, 600)", user, game);
            jdbc.update("INSERT INTO playtime_snapshot (user_id, game_id, taken_on, playtime_minutes) VALUES (?, ?, current_date, 600)", user, game);
            jdbc.update("INSERT INTO game_feedback (user_id, game_id, answer, answered_at) VALUES (?, ?, 'LOVED', now())", user, game);
            jdbc.update("INSERT INTO user_favorite_game (user_id, game_id) VALUES (?, ?)", user, game);
            jdbc.update("INSERT INTO user_hardware (user_id, cpu_raw) VALUES (?, 'Ryzen')", user);
        }
        jdbc.update("INSERT INTO room_invite (room_id, from_user, to_user) VALUES (?, ?, ?), (?, ?, ?)", own, ID, friend, shared, friend, ID);
        jdbc.update("INSERT INTO account_friend (linked_account_id, friend_external_id) VALUES (?, ?), (?, ?)",
                account, "76561198000000002", friendAccount, STEAM_ID);
        jdbc.update("UPDATE room SET filters = '{}', filters_changed_by = ? WHERE id = ?", ID, shared);
        jdbc.update("UPDATE app_user SET referred_by = ?, referred_at = now() WHERE id = ?", ID, friend);
        jdbc.update("INSERT INTO sync_job (type, subject_id, status) VALUES ('LIBRARY_SYNC', ?, 'DONE'), ('LIBRARY_SYNC', ?, 'PENDING'), "
                + "('PROFILE_SYNC', ?, 'PENDING'), ('FRIENDS_SYNC', ?, 'PENDING'), ('LIBRARY_SYNC', ?, 'PENDING')",
                account, account, account, account, friendAccount);
    }

    private List<Map<String, Object>> references() {
        return jdbc.queryForList("""
                SELECT c.conrelid::regclass::text AS tbl, a.attname AS col, c.confrelid::regclass::text AS target
                FROM pg_constraint c JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
                WHERE c.contype = 'f' AND c.conparentid = 0
                  AND c.confrelid IN ('app_user'::regclass, 'linked_account'::regclass)
                """);
    }

    /** Las filas de toda la base donde aparece la persona, por tabla. No hay que acordarse de sumar las tablas nuevas. */
    private Map<String, Integer> traces() {
        Map<String, Integer> found = new TreeMap<>();
        for (String table : jdbc.queryForList("SELECT c.oid::regclass::text FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace "
                + "WHERE n.nspname = 'public' AND c.relkind IN ('r', 'p') AND NOT c.relispartition", String.class)) {
            Integer rows = jdbc.queryForObject("SELECT count(*) FROM " + table + " t WHERE to_jsonb(t)::text LIKE ANY (ARRAY[?, ?, ?])",
                    Integer.class, "%" + NAME + "%", "%" + STEAM_ID + "%", "%" + ID + "%");
            if (rows > 0) {
                found.put(table, rows);
            }
        }
        for (Map<String, Object> r : references()) {
            long id = "app_user".equals(r.get("target")) ? ID : account;
            Integer rows = jdbc.queryForObject("SELECT count(*) FROM " + r.get("tbl") + " WHERE " + r.get("col") + " = ?", Integer.class, id);
            if (rows > 0) {
                found.put(r.get("tbl") + "." + r.get("col"), rows);
            }
        }
        return found;
    }

    @Test
    void leavesNoTraceInAnyTable() throws Exception {
        useEverything();
        // Si falla aca, hay una tabla nueva con datos de personas: sumarla a useEverything().
        assertThat(traces().keySet()).containsAll(references().stream().map(r -> r.get("tbl") + "." + r.get("col")).toList());

        deleteAccount();

        assertThat(traces()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sync_job WHERE subject_id = ?", Integer.class, account)).isZero();
    }

    @Test
    void doesNotTouchTheDataOfOthers() throws Exception {
        useEverything();

        deleteAccount();

        for (String table : List.of("library_entry", "playtime_snapshot", "game_feedback", "user_hardware", "game_acceptance")) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE user_id = ?", Integer.class, friend)).as(table).isEqualTo(1);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sync_job WHERE subject_id = ?", Integer.class, friendAccount)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM game", Integer.class)).isEqualTo(1);
    }

    @Test
    void theRoomGoesToTheOldestMemberAndStaysOpen() throws Exception {
        long third = createUser("Tercero");
        long room = room(ID, "AAAAAA", ID, friend, third);

        deleteAccount();

        mvc.perform(get("/api/v1/rooms/" + room).header("Authorization", "Bearer " + tokens.issue(friend).accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerId").value(friend))
                .andExpect(jsonPath("$.members.length()").value(2));
    }

    @Test
    void aRoomWithNobodyLeftDoesNotStayOpen() throws Exception {
        room(ID, "AAAAAA", ID);
        long left = room(friend, "BBBBBB", ID); // la creo una amiga que ya se fue

        deleteAccount();

        assertThat(jdbc.queryForList("SELECT status FROM room WHERE id = ?", String.class, left)).containsExactly("CLOSED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM room", Integer.class)).isEqualTo(1);
    }

    @Test
    void theGroupStillSeesItsRecommendationWithoutThePerson() throws Exception {
        long room = room(friend, "BBBBBB", friend, ID);
        groupRecommendation(friend, room);

        deleteAccount();

        String body = mvc.perform(get("/api/v1/rooms/" + room + "/recommendations/latest")
                        .header("Authorization", "Bearer " + tokens.issue(friend).accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("Hades"))
                .andExpect(jsonPath("$.items[0].players.length()").value(1))
                .andExpect(jsonPath("$.items[0].players[0].displayName").value("Amiga"))
                .andExpect(jsonPath("$.items[0].hardware.length()").value(1))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(NAME);
        assertThat(jdbc.queryForObject("SELECT accepted_at IS NOT NULL FROM recommendation_item", Boolean.class)).isTrue();
    }

    @Autowired
    ProblemFinder problems;

    @Test
    void aFailedSyncOfADeletedAccountDoesNotRaiseAnAlert() throws Exception {
        jdbc.update("INSERT INTO sync_job (type, subject_id, status, last_error) VALUES ('LIBRARY_SYNC', ?, 'FAILED', 'x')", account);
        assertThat(problems.find()).extracting("key").contains("trabajos:LIBRARY_SYNC");

        deleteAccount();

        assertThat(problems.find()).extracting("key").doesNotContain("trabajos:LIBRARY_SYNC");
    }

    @Test
    void everySessionStopsWorkingRightAway() throws Exception {
        TokenResponse otherPc = tokens.issue(ID);

        deleteAccount();

        mvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + otherPc.accessToken())).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/rooms").header("Authorization", "Bearer " + otherPc.accessToken())).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\": \"" + otherPc.refreshToken() + "\"}")).andExpect(status().isUnauthorized());
    }

    @Autowired
    AccountDeletionService deletion;

    @Test
    void deletingTwiceIsNotAnError() {
        deletion.delete(ID);
        deletion.delete(ID);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM app_user", Integer.class)).isEqualTo(1);
    }

    @Test
    void needsASession() throws Exception {
        mvc.perform(delete("/api/v1/me")).andExpect(status().isUnauthorized());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM app_user", Integer.class)).isEqualTo(2);
    }
}
