package com.gonza.quejugamos.groups;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gonza.quejugamos.auth.TokenService;
import com.gonza.quejugamos.recommendation.Style;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.util.Arrays;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@AutoConfigureMockMvc
class RoomFiltersTest extends IntegrationTestBase {

    private static final String ROGUELIKE = "{\"mode\":\"COOP\",\"styles\":[\"ROGUELIKE\"],\"maxPriceArs\":10000}";

    @Autowired
    MockMvc mvc;

    @Autowired
    TokenService tokens;

    @Autowired
    RoomService rooms;

    long gonza;
    long juan;
    long roomId;

    @BeforeEach
    void setUp() {
        gonza = createUser("Gonza");
        juan = createUser("Juan");
        RoomView room = rooms.create(gonza);
        rooms.join(juan, room.code());
        roomId = room.id();
    }

    private ResultActions change(long user, String filters) throws Exception {
        return mvc.perform(put("/api/v1/rooms/" + roomId + "/filters").contentType(MediaType.APPLICATION_JSON).content(filters)
                .header("Authorization", "Bearer " + tokens.issue(user).accessToken()));
    }

    private ResultActions see(long user) throws Exception {
        return mvc.perform(get("/api/v1/rooms/" + roomId).header("Authorization", "Bearer " + tokens.issue(user).accessToken()))
                .andExpect(status().isOk());
    }

    @Test
    void whatOneChangesTheOtherSeesWithWhoDidIt() throws Exception {
        see(gonza).andExpect(jsonPath("$.filters").isEmpty());

        change(juan, ROGUELIKE).andExpect(status().isOk());

        see(gonza)
                .andExpect(jsonPath("$.filters.version").value(1))
                .andExpect(jsonPath("$.filters.changedById").value(juan))
                .andExpect(jsonPath("$.filters.changedBy").value("Juan"))
                .andExpect(jsonPath("$.filters.values.mode").value("COOP"))
                .andExpect(jsonPath("$.filters.values.styles[0]").value("ROGUELIKE"))
                .andExpect(jsonPath("$.filters.values.maxPriceArs").value(10000))
                .andExpect(jsonPath("$.filters.values.ownership").value("NEW"))
                .andExpect(jsonPath("$.filters.values.freeOnly").value(false));
    }

    @Test
    void theLastChangeWinsAndSendingTheSameIsNotAChange() throws Exception {
        change(juan, ROGUELIKE);
        change(gonza, "{\"mode\":\"PVP\"}").andExpect(jsonPath("$.filters.version").value(2));

        change(juan, "{\"mode\":\"PVP\"}")
                .andExpect(jsonPath("$.filters.version").value(2))
                .andExpect(jsonPath("$.filters.changedBy").value("Gonza"));
    }

    @Test
    void someoneOutsideCannotChangeThemNorKnowTheRoomExists() throws Exception {
        change(createUser("Extraño"), ROGUELIKE).andExpect(status().isNotFound());

        see(gonza).andExpect(jsonPath("$.filters").isEmpty());
    }

    @Test
    void anExpiredRoomDoesNotAcceptChanges() throws Exception {
        jdbc.update("UPDATE room SET expires_at = now() - interval '1 minute'");

        change(gonza, ROGUELIKE).andExpect(status().isConflict());
    }

    @Test
    void nonsenseIsRejected() throws Exception {
        change(gonza, "{\"mode\":\"NO_EXISTE\"}").andExpect(status().isBadRequest());
        change(gonza, "{\"maxPriceArs\":-1}").andExpect(status().isBadRequest());
    }

    @Test
    void everyStyleAtOnceIsValid() throws Exception {
        String all = Arrays.stream(Style.values()).map(s -> "\"" + s + "\"").collect(Collectors.joining(","));

        change(gonza, "{\"styles\":[" + all + "]}").andExpect(status().isOk());
        mvc.perform(get("/api/v1/me/recommendations?styles=" + all.replace("\"", ""))
                .header("Authorization", "Bearer " + tokens.issue(gonza).accessToken())).andExpect(status().isOk());
    }

    @Test
    void filtersFromAnotherVersionDoNotBreakTheRoom() throws Exception {
        jdbc.update("UPDATE room SET filters = '{\"mode\":\"MODO_VIEJO\"}', filters_version = 3");

        see(gonza).andExpect(jsonPath("$.filters").isEmpty()).andExpect(jsonPath("$.members.length()").value(2));
        assertThat(rooms.mine(gonza)).hasSize(1);
    }
}
