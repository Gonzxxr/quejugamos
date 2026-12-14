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
