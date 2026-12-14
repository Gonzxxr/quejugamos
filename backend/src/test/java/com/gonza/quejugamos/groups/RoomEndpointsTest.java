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
    void theGroupGetsGamesTheyCanAllPlayOnlineWithNamedReasons() throws Exception {
        long coop = seed.game("Coop compartido", false, "coop", "Action");
        long singleShared = seed.game("Un jugador compartido", false, "single", "Action");
        long mine = seed.game("Solo lo tengo yo", false, "coop", "Action");
        seed.game("Gratis online", true, "pvp", "Action");
        seed.owns(gonza, coop, 80);
        seed.owns(juan, coop, 3);
        seed.owns(gonza, singleShared, 100);
        seed.owns(juan, singleShared, 100);
        seed.owns(gonza, mine, 100);
        JsonNode room = createRoom(gonza);
        join(juan, room.get("code").asText());

        mvc.perform(post("/api/v1/rooms/" + room.get("id").asLong() + "/recommendations").header("Authorization", bearer(juan)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("GROUP"))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Coop compartido"))
                .andExpect(jsonPath("$.items[0].reasons").value(org.hamcrest.Matchers.hasItems(
                        "Lo tienen todos", "Cooperativo online", "Gonza le dedicó 80 horas")))
                .andExpect(jsonPath("$.items[0].players.length()").value(2))
                .andExpect(jsonPath("$.items[1].name").value("Gratis online"))
                .andExpect(jsonPath("$.items[1].reasons").value(org.hamcrest.Matchers.hasItem("Gratis: Gonza y Juan lo pueden bajar")))
                .andExpect(jsonPath("$.message").value("Solo encontramos 2 para jugar todos juntos."));

        assertThat(jdbc.queryForObject("SELECT room_id FROM recommendation", Long.class)).isEqualTo(room.get("id").asLong());
        assertThat(jdbc.queryForObject("SELECT requested_by FROM recommendation", Long.class)).isEqualTo(juan);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM recommendation_member", Integer.class)).isEqualTo(2);
    }

    @Test
    void aFreeOnlyRoomOnlyRecommendsFreeGames() throws Exception {
        long paid = seed.game("Pago", false, "coop", "Action");
        seed.owns(gonza, paid, 10);
        seed.owns(juan, paid, 10);
        seed.game("Gratis", true, "coop", "Action");
        String body = mvc.perform(post("/api/v1/rooms").header("Authorization", bearer(gonza))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"freeOnly\":true}"))
                .andExpect(jsonPath("$.freeOnly").value(true))
                .andReturn().getResponse().getContentAsString();
        JsonNode room = json.readTree(body);
        join(juan, room.get("code").asText());

        mvc.perform(post("/api/v1/rooms/" + room.get("id").asLong() + "/recommendations").header("Authorization", bearer(gonza)))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Gratis"));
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
