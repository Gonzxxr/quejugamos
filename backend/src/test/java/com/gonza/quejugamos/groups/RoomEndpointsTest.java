package com.gonza.quejugamos.groups;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gonza.quejugamos.auth.TokenService;
import com.gonza.quejugamos.support.CatalogSeeder;
import com.gonza.quejugamos.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@AutoConfigureMockMvc
class RoomEndpointsTest extends IntegrationTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    TokenService tokens;

    @Autowired
    ObjectMapper json;

    CatalogSeeder seed;
    long gonza;
    long juan;
    long pedro;

    @BeforeEach
    void setUp() {
        seed = new CatalogSeeder(jdbc);
        gonza = createUser("Gonza");
        juan = createUser("Juan");
        pedro = createUser("Pedro");
    }

    private String bearer(long userId) {
        return "Bearer " + tokens.issue(userId).accessToken();
    }

    private JsonNode createRoom(long owner) throws Exception {
        String body = mvc.perform(post("/api/v1/rooms").header("Authorization", bearer(owner)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private ResultActions join(long userId, String code) throws Exception {
        return mvc.perform(post("/api/v1/rooms/join").header("Authorization", bearer(userId))
                .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + code + "\"}"));
    }

    @Test
    void creatingARoomGivesAShortCodeAndTheOwnerIsInside() throws Exception {
        JsonNode room = createRoom(gonza);

        assertThat(room.get("code").asText()).matches("[A-HJ-KM-NP-Z2-9]{6}");
        assertThat(room.get("members")).hasSize(1);
        assertThat(room.get("members").get(0).get("displayName").asText()).isEqualTo("Gonza");
        assertThat(room.get("ownerId").asLong()).isEqualTo(gonza);
    }

    @Test
    void aFriendJoinsWithTheCodeInAnyCase() throws Exception {
        String code = createRoom(gonza).get("code").asText();

        join(juan, " " + code.toLowerCase() + " ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members.length()").value(2))
                .andExpect(jsonPath("$.members[1].displayName").value("Juan"));
    }

    private ResultActions joinInvitedBy(long userId, String code, Long invitedBy) throws Exception {
        return mvc.perform(post("/api/v1/rooms/join").header("Authorization", bearer(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + code + "\",\"invitedBy\":" + invitedBy + "}"));
    }

    private Long invitedBy(long roomUserId) {
        return jdbc.queryForObject("SELECT invited_by FROM room_member WHERE user_id = ?", Long.class, roomUserId);
    }

    private Long referredBy(long userId) {
        return jdbc.queryForObject("SELECT referred_by FROM app_user WHERE id = ?", Long.class, userId);
    }

    @Test
    void joiningByLinkRecordsWhoInvitedAndWhoBroughtTheNewAccount() throws Exception {
        String code = createRoom(gonza).get("code").asText();

        joinInvitedBy(juan, code, gonza).andExpect(status().isOk());

        assertThat(invitedBy(juan)).isEqualTo(gonza);
        assertThat(referredBy(juan)).isEqualTo(gonza);
        assertThat(jdbc.queryForObject("SELECT referred_at IS NOT NULL FROM app_user WHERE id = ?", Boolean.class, juan)).isTrue();
    }

    @Test
    void typingTheCodeByHandRecordsNoInviter() throws Exception {
        String code = createRoom(gonza).get("code").asText();

        join(juan, code).andExpect(status().isOk());

        assertThat(invitedBy(juan)).isNull();
        assertThat(referredBy(juan)).isNull();
    }

    @Test
    void anInviterWhoIsNotInTheRoomOrIsTheSamePersonIsIgnored() throws Exception {
        String code = createRoom(gonza).get("code").asText();

        // Pedro no esta en la sala: no puede figurar como quien invito.
        joinInvitedBy(juan, code, pedro).andExpect(status().isOk());
        // Y nadie se invita a si mismo.
        joinInvitedBy(gonza, code, gonza).andExpect(status().isOk());
        // Un id que no existe tampoco rompe nada.
        joinInvitedBy(pedro, code, 999_999L).andExpect(status().isOk());

        assertThat(invitedBy(juan)).isNull();
        assertThat(referredBy(juan)).isNull();
        assertThat(referredBy(pedro)).isNull();
        assertThat(referredBy(gonza)).isNull();
    }

    @Test
    void anAccountIsOnlyBroughtInOnceEvenIfItJoinsAnotherRoomLater() throws Exception {
        String roomOfGonza = createRoom(gonza).get("code").asText();
        String roomOfPedro = createRoom(pedro).get("code").asText();

        joinInvitedBy(juan, roomOfGonza, gonza).andExpect(status().isOk());
        joinInvitedBy(juan, roomOfPedro, pedro).andExpect(status().isOk());

        assertThat(referredBy(juan)).isEqualTo(gonza);
        // Pero cada entrada a una sala si anota quien compartio ese link.
        assertThat(jdbc.queryForObject("SELECT invited_by FROM room_member m JOIN room r ON r.id = m.room_id WHERE m.user_id = ? AND r.owner_id = ?",
                Long.class, juan, pedro)).isEqualTo(pedro);
    }

    @Test
    void anOldAccountThatAlreadyUsedRoomsIsNotCountedAsBroughtIn() throws Exception {
        String roomOfPedro = createRoom(pedro).get("code").asText();
        join(juan, roomOfPedro).andExpect(status().isOk());
        String roomOfGonza = createRoom(gonza).get("code").asText();

        joinInvitedBy(juan, roomOfGonza, gonza).andExpect(status().isOk());

        assertThat(referredBy(juan)).isNull();
    }

    @Test
    void anAccountOlderThanAWeekIsNotCountedAsBroughtIn() throws Exception {
        jdbc.update("UPDATE app_user SET created_at = now() - interval '8 days' WHERE id = ?", juan);
        String code = createRoom(gonza).get("code").asText();

        joinInvitedBy(juan, code, gonza).andExpect(status().isOk());

        assertThat(referredBy(juan)).isNull();
    }

    @Test
    void joiningTwiceDoesNotDuplicateTheMember() throws Exception {
        String code = createRoom(gonza).get("code").asText();
        join(juan, code);

        join(juan, code).andExpect(jsonPath("$.members.length()").value(2));
    }

    @Test
    void aWrongCodeIsNotFound() throws Exception {
        join(juan, "ZZZZZZ").andExpect(status().isNotFound());
    }

    @Test
    void tooManyWrongCodesAreBlockedForAWhile() throws Exception {
        String code = createRoom(gonza).get("code").asText();
        for (int i = 0; i < RoomService.MAX_FAILED_JOINS; i++) {
            join(juan, "MAL" + i).andExpect(status().isNotFound());
        }

        // Ni siquiera el codigo correcto entra mientras dura el bloqueo.
        join(juan, code).andExpect(status().isTooManyRequests());
        // El bloqueo es de ese usuario, no de todos.
        join(pedro, code).andExpect(status().isOk());
    }

    @Test
    void aFullRoomRejectsNewMembers() throws Exception {
        String code = createRoom(gonza).get("code").asText();
        for (int i = 1; i < RoomService.MAX_MEMBERS; i++) {
            join(createUser("Amigo " + i), code).andExpect(status().isOk());
        }

        join(juan, code).andExpect(status().isConflict());
    }

    @Test
    void anExpiredRoomCannotBeJoined() throws Exception {
        String code = createRoom(gonza).get("code").asText();
        jdbc.update("UPDATE room SET expires_at = now() - interval '1 minute'");

        join(juan, code).andExpect(status().isNotFound());
    }

    @Test
    void outsidersCannotSeeARoomOrAskForItsRecommendation() throws Exception {
        long roomId = createRoom(gonza).get("id").asLong();

        mvc.perform(get("/api/v1/rooms/" + roomId).header("Authorization", bearer(juan))).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/rooms/" + roomId + "/recommendations").header("Authorization", bearer(juan)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/rooms/" + roomId).header("Authorization", bearer(gonza))).andExpect(status().isOk());
    }

    @Test
    void theGroupGetsNewGamesTheyCanAllPlayOnlineWithNamedReasons() throws Exception {
        long vampire = seed.game("Vampire Survivors", false, "coop", "Action");
        seed.tags(vampire, "Roguelike", "Bullet Hell");
        seed.owns(gonza, vampire, 80);
        seed.owns(juan, vampire, 3);
        long brotato = seed.game("Brotato", false, "coop", "Action");
        seed.tags(brotato, "Roguelike", "Bullet Hell").price(brotato, 499, 0);
        seed.ownsMinutes(juan, brotato, 0);
        long singlePlayer = seed.game("Solo un jugador", false, "single", "Action");
        seed.tags(singlePlayer, "Roguelike");
        seed.usdArs("1000");
        JsonNode room = createRoom(gonza);
        join(juan, room.get("code").asText());

        mvc.perform(post("/api/v1/rooms/" + room.get("id").asLong() + "/recommendations").header("Authorization", bearer(juan)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("GROUP"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Brotato"))
                .andExpect(jsonPath("$.items[0].ownedBy[0]").value("Juan"))
                .andExpect(jsonPath("$.items[0].reasons").value(org.hamcrest.Matchers.hasItems(
                        "Parecido a Vampire Survivors, que Gonza jugó 80 horas",
                        "Juan ya lo tiene",
                        "Cooperativo online")))
                .andExpect(jsonPath("$.items[0].players.length()").value(2))
                .andExpect(jsonPath("$.message").value("Solo encontramos 1 para jugar todos juntos."));

        assertThat(jdbc.queryForObject("SELECT room_id FROM recommendation", Long.class)).isEqualTo(room.get("id").asLong());
        assertThat(jdbc.queryForObject("SELECT requested_by FROM recommendation", Long.class)).isEqualTo(juan);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM recommendation_member", Integer.class)).isEqualTo(2);
    }

    @Test
    void theGroupChoosesBudgetAndModeInEachRequest() throws Exception {
        long pricey = seed.game("Caro coop", false, "coop", "Action");
        seed.price(pricey, 5999, 0);
        seed.game("Gratis PvP", true, "pvp", "Action");
        seed.usdArs("1000");
        JsonNode room = createRoom(gonza);
        join(juan, room.get("code").asText());
        String url = "/api/v1/rooms/" + room.get("id").asLong() + "/recommendations";

        mvc.perform(post(url).header("Authorization", bearer(gonza)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"maxPriceArs\": 20000}"))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.contains("Gratis PvP")));
        mvc.perform(post(url).header("Authorization", bearer(gonza)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mode\": \"COOP\"}"))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.contains("Caro coop")));
    }

    @Test
    void theGroupCanAskForMoreThanThree() throws Exception {
        for (int i = 1; i <= 6; i++) {
            long g = seed.game("Coop " + i, true, "coop", "Action");
            seed.tags(g, "Roguelike");
        }
        JsonNode room = createRoom(gonza);
        join(juan, room.get("code").asText());
        String url = "/api/v1/rooms/" + room.get("id").asLong() + "/recommendations";

        mvc.perform(post(url).header("Authorization", bearer(gonza)))
                .andExpect(jsonPath("$.items.length()").value(3));
        mvc.perform(post(url).header("Authorization", bearer(gonza)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"limit\": 6}"))
                .andExpect(jsonPath("$.items.length()").value(6));
        mvc.perform(post(url).header("Authorization", bearer(gonza)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"limit\": 100}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aGroupWithNothingInCommonGetsAnExplanation() throws Exception {
        JsonNode room = createRoom(gonza);
        join(juan, room.get("code").asText());

        mvc.perform(post("/api/v1/rooms/" + room.get("id").asLong() + "/recommendations").header("Authorization", bearer(gonza)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("No encontramos juegos")));
    }

    @Test
    void anExpiredRoomCannotBeUsedForRecommendations() throws Exception {
        long roomId = createRoom(gonza).get("id").asLong();
        jdbc.update("UPDATE room SET expires_at = now() - interval '1 minute'");

        mvc.perform(post("/api/v1/rooms/" + roomId + "/recommendations").header("Authorization", bearer(gonza)))
                .andExpect(status().isConflict());
    }

    @Test
    void leavingRemovesYouAndTheLastOneOutClosesTheRoom() throws Exception {
        JsonNode room = createRoom(gonza);
        long roomId = room.get("id").asLong();
        join(juan, room.get("code").asText());

        mvc.perform(post("/api/v1/rooms/" + roomId + "/leave").header("Authorization", bearer(juan))).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT status FROM room", String.class)).isEqualTo("OPEN");

        mvc.perform(post("/api/v1/rooms/" + roomId + "/leave").header("Authorization", bearer(gonza))).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT status FROM room", String.class)).isEqualTo("CLOSED");
        join(juan, room.get("code").asText()).andExpect(status().isNotFound());
    }

    // --- lo que necesita la app: mis salas, avatares, resultado compartido y elegir ---

    /** Sala con Gonza y Juan, y un juego coop que pueden jugar juntos. Devuelve el id de la sala. */
    private long roomWithAGame() throws Exception {
        long vampire = seed.game("Vampire Survivors", false, "coop", "Action");
        seed.tags(vampire, "Roguelike", "Bullet Hell");
        seed.owns(gonza, vampire, 80);
        seed.owns(juan, vampire, 10);
        for (String name : new String[] {"Brotato", "Deep Rock Galactic", "Risk of Rain 2"}) {
            long g = seed.game(name, true, "coop", "Action");
            seed.tags(g, "Roguelike", "Bullet Hell");
        }
        JsonNode room = createRoom(gonza);
        join(juan, room.get("code").asText());
        return room.get("id").asLong();
    }

    private JsonNode recommend(long roomId, long userId) throws Exception {
        return json.readTree(mvc.perform(post("/api/v1/rooms/" + roomId + "/recommendations").header("Authorization", bearer(userId)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private ResultActions accept(long roomId, long recommendationId, long userId, long gameId) throws Exception {
        return mvc.perform(post("/api/v1/rooms/" + roomId + "/recommendations/" + recommendationId + "/accept")
                .header("Authorization", bearer(userId)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"gameId\": " + gameId + "}"));
    }

    @Test
    void myRoomsListsOnlyOpenRoomsImIn() throws Exception {
        long mine = createRoom(gonza).get("id").asLong();
        long closed = createRoom(gonza).get("id").asLong();
        mvc.perform(post("/api/v1/rooms/" + closed + "/leave").header("Authorization", bearer(gonza)));
        long expired = createRoom(gonza).get("id").asLong();
        jdbc.update("UPDATE room SET expires_at = now() - interval '1 minute' WHERE id = ?", expired);
        createRoom(juan);

        mvc.perform(get("/api/v1/me/rooms").header("Authorization", bearer(gonza)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(mine));
    }

    @Test
    void membersCarryTheirSteamAvatar() throws Exception {
        jdbc.update("UPDATE app_user SET avatar_url = 'https://avatars.steamstatic.com/a_full.jpg' WHERE id = ?", gonza);

        mvc.perform(post("/api/v1/rooms").header("Authorization", bearer(gonza)))
                .andExpect(jsonPath("$.members[0].avatarUrl").value("https://avatars.steamstatic.com/a_full.jpg"));
    }

    @Test
    void everyoneInTheRoomSeesTheSameLatestRecommendation() throws Exception {
        long roomId = roomWithAGame();
        mvc.perform(get("/api/v1/rooms/" + roomId).header("Authorization", bearer(juan)))
                .andExpect(jsonPath("$.latest").value(org.hamcrest.Matchers.nullValue()));
        mvc.perform(get("/api/v1/rooms/" + roomId + "/recommendations/latest").header("Authorization", bearer(juan)))
                .andExpect(status().isNotFound());

        JsonNode asked = recommend(roomId, gonza);

        mvc.perform(get("/api/v1/rooms/" + roomId).header("Authorization", bearer(juan)))
                .andExpect(jsonPath("$.latest.id").value(asked.get("id").asLong()))
                .andExpect(jsonPath("$.latest.requestedBy").value("Gonza"))
                .andExpect(jsonPath("$.latest.chosen").value(org.hamcrest.Matchers.nullValue()));
        String shared = mvc.perform(get("/api/v1/rooms/" + roomId + "/recommendations/latest").header("Authorization", bearer(juan)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(shared)).isEqualTo(asked);
    }

    @Test
    void outsidersCannotSeeTheSharedResultNorChoose() throws Exception {
        long roomId = roomWithAGame();
        JsonNode asked = recommend(roomId, gonza);
        long game = asked.get("items").get(0).get("gameId").asLong();

        mvc.perform(get("/api/v1/rooms/" + roomId + "/recommendations/latest").header("Authorization", bearer(pedro)))
                .andExpect(status().isNotFound());
        accept(roomId, asked.get("id").asLong(), pedro, game).andExpect(status().isNotFound());
    }

    @Test
    void choosingAGameIsSeenByEveryoneAndRecordsTheAcceptance() throws Exception {
        long roomId = roomWithAGame();
        JsonNode asked = recommend(roomId, gonza);
        long recId = asked.get("id").asLong();
        JsonNode second = asked.get("items").get(1);

        accept(roomId, recId, juan, second.get("gameId").asLong())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latest.chosen.gameId").value(second.get("gameId").asLong()))
                .andExpect(jsonPath("$.latest.chosen.name").value(second.get("name").asText()))
                .andExpect(jsonPath("$.latest.chosen.chosenBy").value("Juan"));

        mvc.perform(get("/api/v1/rooms/" + roomId).header("Authorization", bearer(gonza)))
                .andExpect(jsonPath("$.latest.chosen.name").value(second.get("name").asText()));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM recommendation_item WHERE accepted_at IS NOT NULL", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT accepted_by FROM recommendation_item WHERE accepted_at IS NOT NULL", Long.class)).isEqualTo(juan);
    }

    @Test
    void choosingAgainShowsTheLastChoiceButEveryChoiceIsMeasured() throws Exception {
        long roomId = roomWithAGame();
        JsonNode asked = recommend(roomId, gonza);
        long recId = asked.get("id").asLong();
        accept(roomId, recId, juan, asked.get("items").get(0).get("gameId").asLong());

        accept(roomId, recId, gonza, asked.get("items").get(1).get("gameId").asLong())
                .andExpect(jsonPath("$.latest.chosen.chosenBy").value("Gonza"))
                .andExpect(jsonPath("$.latest.chosen.gameId").value(asked.get("items").get(1).get("gameId").asLong()));
        // Los dos juegos elegidos se miden, para cada integrante (D-19).
        assertThat(jdbc.queryForObject("SELECT count(*) FROM recommendation_item WHERE accepted_at IS NOT NULL", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM game_acceptance WHERE kind = 'CHOSEN'", Integer.class)).isEqualTo(4);

        recommend(roomId, juan);
        mvc.perform(get("/api/v1/rooms/" + roomId).header("Authorization", bearer(gonza)))
                .andExpect(jsonPath("$.latest.chosen").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void onlyAGameFromThatRecommendationCanBeChosen() throws Exception {
        long roomId = roomWithAGame();
        long recId = recommend(roomId, gonza).get("id").asLong();
        long notRecommended = seed.game("Otro", true, "coop", "Action");

        accept(roomId, recId, gonza, notRecommended).andExpect(status().isBadRequest());
        long otherRoom = createRoom(gonza).get("id").asLong();
        accept(otherRoom, recId, gonza, notRecommended).andExpect(status().isNotFound());
    }

    @Test
    void joinNeedsACode() throws Exception {
        mvc.perform(post("/api/v1/rooms/join").header("Authorization", bearer(juan))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void codesUseOnlyUnambiguousCharacters() {
        for (int i = 0; i < 200; i++) {
            assertThat(RoomService.newCode()).hasSize(6).doesNotContain("0", "O", "1", "I", "L");
        }
    }
}
