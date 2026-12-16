package com.gonza.quejugamos.groups;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gonza.quejugamos.auth.TokenService;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@AutoConfigureMockMvc
class InviteEndpointsTest extends IntegrationTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    TokenService tokens;

    @Autowired
    ObjectMapper json;

    long gonza;
    long juan;
    long pedro;
    long extrano;
    long gonzaSteam;
    long juanSteam;

    @BeforeEach
    void setUp() {
        gonza = createUser("Gonza");
        gonzaSteam = createSteamAccount(gonza, "76561198000000001");
        juan = createUser("Juan");
        juanSteam = createSteamAccount(juan, "76561198000000002");
        pedro = createUser("Pedro");
        createSteamAccount(pedro, "76561198000000003");
        extrano = createUser("Extraño");
        createSteamAccount(extrano, "76561198000000009");
    }

    private String bearer(long userId) {
        return "Bearer " + tokens.issue(userId).accessToken();
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private JsonNode createRoom(long owner) throws Exception {
        return body(mvc.perform(post("/api/v1/rooms").header("Authorization", bearer(owner))).andExpect(status().isCreated()));
    }

    private void joinByCode(long user, String code) throws Exception {
        mvc.perform(post("/api/v1/rooms/join").header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + code + "\"}")).andExpect(status().isOk());
    }

    /** Gonza y Juan ya compartieron una sala (vieja). */
    private void playedTogether(long a, long b) throws Exception {
        String code = createRoom(a).get("code").asText();
        joinByCode(b, code);
    }

    private void steamFriends(long linkedAccountId, String... friendSteamIds) {
        for (String f : friendSteamIds) {
            jdbc.update("INSERT INTO account_friend (linked_account_id, friend_external_id) VALUES (?, ?)", linkedAccountId, f);
        }
    }

    private ResultActions invitables(long me, long roomId) throws Exception {
        return mvc.perform(get("/api/v1/rooms/" + roomId + "/invitables").header("Authorization", bearer(me)));
    }

    private List<String> invitableNames(long me, long roomId) throws Exception {
        List<String> names = new ArrayList<>();
        body(invitables(me, roomId).andExpect(status().isOk())).get("people").forEach(p -> names.add(p.get("displayName").asText()));
        return names;
    }

    private ResultActions invite(long me, long roomId, long to) throws Exception {
        return mvc.perform(post("/api/v1/rooms/" + roomId + "/invites").header("Authorization", bearer(me))
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":" + to + "}"));
    }

    private JsonNode myInvites(long me) throws Exception {
        return body(mvc.perform(get("/api/v1/me/invites").header("Authorization", bearer(me))).andExpect(status().isOk()));
    }

    private ResultActions accept(long me, long inviteId) throws Exception {
        return mvc.perform(post("/api/v1/me/invites/" + inviteId + "/accept").header("Authorization", bearer(me)));
    }

    private ResultActions decline(long me, long inviteId) throws Exception {
        return mvc.perform(post("/api/v1/me/invites/" + inviteId + "/decline").header("Authorization", bearer(me)));
    }

    // --- Gente para invitar ---

    @Test
    void whoSharedARoomWithMeCanBeInvitedButStrangersCannot() throws Exception {
        playedTogether(gonza, juan);
        long room = createRoom(gonza).get("id").asLong();

        JsonNode people = body(invitables(gonza, room).andExpect(status().isOk())).get("people");

        assertThat(people).hasSize(1);
        assertThat(people.get(0).get("displayName").asText()).isEqualTo("Juan");
        assertThat(people.get(0).get("playedTogether").asBoolean()).isTrue();
        assertThat(people.get(0).get("steamFriend").asBoolean()).isFalse();
        assertThat(people.get(0).get("invited").asBoolean()).isFalse();
    }

    @Test
    void sharingAGroupRecommendationAlsoCountsEvenAfterLeavingTheRoom() throws Exception {
        long rec = jdbc.queryForObject("INSERT INTO recommendation (requested_by, mode) VALUES (?, 'GROUP') RETURNING id", Long.class, gonza);
        jdbc.update("INSERT INTO recommendation_member (recommendation_id, user_id) VALUES (?, ?), (?, ?)", rec, gonza, rec, pedro);
        long room = createRoom(gonza).get("id").asLong();

        assertThat(invitableNames(gonza, room)).containsExactly("Pedro");
    }

    @Test
    void steamFriendsWhoUseTheAppShowUpWhicheverOfTheTwoHasThePublicList() throws Exception {
        // Gonza tiene a Juan en su lista publica; Pedro tiene a Gonza en la suya (la de Gonza no lo dice).
        steamFriends(gonzaSteam, "76561198000000002", "76561198999999999");
        long pedroSteam = jdbc.queryForObject("SELECT id FROM linked_account WHERE user_id = ?", Long.class, pedro);
        steamFriends(pedroSteam, "76561198000000001");
        long room = createRoom(gonza).get("id").asLong();

        JsonNode people = body(invitables(gonza, room)).get("people");

        assertThat(people).extracting(p -> p.get("displayName").asText()).containsExactly("Juan", "Pedro");
        assertThat(people.get(0).get("steamFriend").asBoolean()).isTrue();
        // Y Pedro, desde su lado, tambien ve a Gonza.
        long pedrosRoom = createRoom(pedro).get("id").asLong();
        assertThat(invitableNames(pedro, pedrosRoom)).containsExactly("Gonza");
    }

    @Test
    void whoIsAlreadyInTheRoomIsNotListedAndPeopleWhoPlayedTogetherGoFirst() throws Exception {
        steamFriends(gonzaSteam, "76561198000000003");
        playedTogether(gonza, juan);
        JsonNode room = createRoom(gonza);
        assertThat(invitableNames(gonza, room.get("id").asLong())).containsExactly("Juan", "Pedro");

        joinByCode(juan, room.get("code").asText());

        assertThat(invitableNames(gonza, room.get("id").asLong())).containsExactly("Pedro");
    }

    @Test
    void theListSaysWhenMyOwnSteamFriendsListIsPrivate() throws Exception {
        long room = createRoom(gonza).get("id").asLong();
        invitables(gonza, room).andExpect(jsonPath("$.steamFriendsPrivate").value(false));

        jdbc.update("UPDATE linked_account SET friends_private = TRUE WHERE id = ?", gonzaSteam);

        invitables(gonza, room).andExpect(jsonPath("$.steamFriendsPrivate").value(true));
    }

    @Test
    void outsidersCannotSeeWhoToInviteToARoom() throws Exception {
        long room = createRoom(gonza).get("id").asLong();

        invitables(juan, room).andExpect(status().isNotFound());
    }

    // --- Invitar ---

    @Test
    void invitingSomeoneKnownShowsThemTheInviteWithWhoAndWhere() throws Exception {
        playedTogether(gonza, juan);
        JsonNode room = createRoom(gonza);
        long roomId = room.get("id").asLong();

        invite(gonza, roomId, juan).andExpect(status().isNoContent());

        JsonNode invites = myInvites(juan);
        assertThat(invites).hasSize(1);
        assertThat(invites.get(0).get("roomId").asLong()).isEqualTo(roomId);
        assertThat(invites.get(0).get("code").asText()).isEqualTo(room.get("code").asText());
        assertThat(invites.get(0).get("from").get("displayName").asText()).isEqualTo("Gonza");
        assertThat(invites.get(0).get("members").asInt()).isEqualTo(1);
        assertThat(body(invitables(gonza, roomId)).get("people").get(0).get("invited").asBoolean()).isTrue();
        // A los demas no les llega nada.
        assertThat(myInvites(pedro)).isEmpty();
    }

    @Test
    void invitingTwiceDoesNotDuplicateTheInvite() throws Exception {
        playedTogether(gonza, juan);
        long roomId = createRoom(gonza).get("id").asLong();

        invite(gonza, roomId, juan).andExpect(status().isNoContent());
        invite(gonza, roomId, juan).andExpect(status().isNoContent());

        assertThat(myInvites(juan)).hasSize(1);
    }

    @Test
    void strangersMyselfAndUnknownIdsCannotBeInvitedAndLookTheSame() throws Exception {
        long roomId = createRoom(gonza).get("id").asLong();

        invite(gonza, roomId, extrano).andExpect(status().isNotFound());
        invite(gonza, roomId, gonza).andExpect(status().isNotFound());
        invite(gonza, roomId, 999_999).andExpect(status().isNotFound());

        assertThat(myInvites(extrano)).isEmpty();
    }

    @Test
    void onlyMembersCanInviteToARoom() throws Exception {
        playedTogether(juan, pedro);
        long gonzasRoom = createRoom(gonza).get("id").asLong();

        // Juan conoce a Pedro, pero no esta en la sala de Gonza.
        invite(juan, gonzasRoom, pedro).andExpect(status().isNotFound());
    }

    @Test
    void anExpiredRoomCannotInvite() throws Exception {
        playedTogether(gonza, juan);
        long roomId = createRoom(gonza).get("id").asLong();
        jdbc.update("UPDATE room SET expires_at = now() - interval '1 minute' WHERE id = ?", roomId);

        invite(gonza, roomId, juan).andExpect(status().isConflict());
    }

    @Test
    void someoneWhoDeclinedIsNotInvitedAgainToTheSameRoom() throws Exception {
        playedTogether(gonza, juan);
        long roomId = createRoom(gonza).get("id").asLong();
        invite(gonza, roomId, juan);
        decline(juan, myInvites(juan).get(0).get("id").asLong()).andExpect(status().isNoContent());

        invite(gonza, roomId, juan).andExpect(status().isNoContent());

        assertThat(myInvites(juan)).isEmpty();
    }

    @Test
    void tooManyInvitesInAnHourAreBlocked() throws Exception {
        long roomId = createRoom(gonza).get("id").asLong();
        List<Long> friends = new ArrayList<>();
        for (int i = 0; i <= InviteService.MAX_INVITES_PER_HOUR; i++) {
            friends.add(createUser("Amigo " + i));
        }
        // Todos compartieron una recomendacion de grupo con Gonza.
        long rec = jdbc.queryForObject("INSERT INTO recommendation (requested_by, mode) VALUES (?, 'GROUP') RETURNING id", Long.class, gonza);
        jdbc.update("INSERT INTO recommendation_member (recommendation_id, user_id) VALUES (?, ?)", rec, gonza);
        for (long f : friends) {
            jdbc.update("INSERT INTO recommendation_member (recommendation_id, user_id) VALUES (?, ?) ON CONFLICT DO NOTHING", rec, f);
        }

        for (int i = 0; i < InviteService.MAX_INVITES_PER_HOUR; i++) {
            invite(gonza, roomId, friends.get(i)).andExpect(status().isNoContent());
        }
        invite(gonza, roomId, friends.get(InviteService.MAX_INVITES_PER_HOUR)).andExpect(status().isTooManyRequests());
    }

    // --- Recibir ---

    @Test
    void invitesToExpiredRoomsOrRoomsIAmAlreadyInAreNotShown() throws Exception {
        playedTogether(gonza, juan);
        playedTogether(pedro, juan);
        long gonzasRoom = createRoom(gonza).get("id").asLong();
        JsonNode pedrosRoom = createRoom(pedro);
        invite(gonza, gonzasRoom, juan);
        invite(pedro, pedrosRoom.get("id").asLong(), juan);
        assertThat(myInvites(juan)).hasSize(2);

        jdbc.update("UPDATE room SET expires_at = now() - interval '1 minute' WHERE id = ?", gonzasRoom);
        joinByCode(juan, pedrosRoom.get("code").asText());

        assertThat(myInvites(juan)).isEmpty();
    }

    @Test
    void acceptingEntersTheRoomAndRecordsWhoInvited() throws Exception {
        playedTogether(gonza, juan);
        long roomId = createRoom(gonza).get("id").asLong();
        invite(gonza, roomId, juan);
        long inviteId = myInvites(juan).get(0).get("id").asLong();

        accept(juan, inviteId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(roomId))
                .andExpect(jsonPath("$.members.length()").value(2));

        assertThat(jdbc.queryForObject("SELECT invited_by FROM room_member WHERE room_id = ? AND user_id = ?", Long.class, roomId, juan))
                .isEqualTo(gonza);
        assertThat(jdbc.queryForObject("SELECT status FROM room_invite WHERE id = ?", String.class, inviteId)).isEqualTo("ACCEPTED");
        assertThat(myInvites(juan)).isEmpty();
    }

    @Test
    void aNewAccountBroughtInByAnInviteCountsAsReferred() throws Exception {
        // Pedro es amigo de Steam de Gonza y nunca uso salas.
        steamFriends(gonzaSteam, "76561198000000003");
        long roomId = createRoom(gonza).get("id").asLong();
        invite(gonza, roomId, pedro);

        accept(pedro, myInvites(pedro).get(0).get("id").asLong()).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT referred_by FROM app_user WHERE id = ?", Long.class, pedro)).isEqualTo(gonza);
    }

    @Test
    void ifSeveralInvitedMeToTheSameRoomAcceptingOneResolvesThemAll() throws Exception {
        playedTogether(gonza, juan);
        playedTogether(gonza, pedro);
        playedTogether(pedro, juan);
        JsonNode room = createRoom(gonza);
        long roomId = room.get("id").asLong();
        joinByCode(pedro, room.get("code").asText());
        invite(gonza, roomId, juan);
        // Pedro invita a la misma sala: como ya hay una pendiente para Juan, no se duplica.
        invite(pedro, roomId, juan);
        assertThat(myInvites(juan)).hasSize(1);

        accept(juan, myInvites(juan).get(0).get("id").asLong()).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM room_invite WHERE status = 'PENDING'", Integer.class)).isZero();
    }

    @Test
    void someoneElsesInviteOrAnAnsweredOneDoesNotExist() throws Exception {
        playedTogether(gonza, juan);
        long roomId = createRoom(gonza).get("id").asLong();
        invite(gonza, roomId, juan);
        long inviteId = myInvites(juan).get(0).get("id").asLong();

        accept(pedro, inviteId).andExpect(status().isNotFound());
        decline(pedro, inviteId).andExpect(status().isNotFound());
        decline(juan, inviteId).andExpect(status().isNoContent());
        accept(juan, inviteId).andExpect(status().isNotFound());
    }

    @Test
    void acceptingAfterTheRoomExpiredIsAConflict() throws Exception {
        playedTogether(gonza, juan);
        long roomId = createRoom(gonza).get("id").asLong();
        invite(gonza, roomId, juan);
        long inviteId = myInvites(juan).get(0).get("id").asLong();
        jdbc.update("UPDATE room SET expires_at = now() - interval '1 minute' WHERE id = ?", roomId);

        accept(juan, inviteId).andExpect(status().isConflict());
    }

    @Test
    void acceptingIntoAFullRoomIsAConflict() throws Exception {
        playedTogether(gonza, juan);
        JsonNode room = createRoom(gonza);
        long roomId = room.get("id").asLong();
        invite(gonza, roomId, juan);
        for (int i = 1; i < RoomService.MAX_MEMBERS; i++) {
            joinByCode(createUser("Amigo " + i), room.get("code").asText());
        }

        accept(juan, myInvites(juan).get(0).get("id").asLong()).andExpect(status().isConflict());
    }
}
