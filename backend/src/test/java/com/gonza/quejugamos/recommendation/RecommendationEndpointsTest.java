package com.gonza.quejugamos.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gonza.quejugamos.auth.TokenService;
import com.gonza.quejugamos.support.CatalogSeeder;
import com.gonza.quejugamos.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class RecommendationEndpointsTest extends IntegrationTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    TokenService tokens;

    CatalogSeeder seed;
    long gonza;
    String bearer;

    @BeforeEach
    void setUp() {
        seed = new CatalogSeeder(jdbc);
        gonza = createUser("Gonza");
        bearer = "Bearer " + tokens.issue(gonza).accessToken();
    }

    @Test
    void requiresAToken() throws Exception {
        mvc.perform(get("/api/v1/me/recommendations")).andExpect(status().isUnauthorized());
    }

    @Test
    void recommendsUpToThreeGamesWithReasonsAndScores() throws Exception {
        seed.owns(gonza, seed.game("RPG favorito", false, "single", "RPG"), 300);
        seed.owns(gonza, seed.game("Shooter", false, "multi", "Action"), 20);
        seed.owns(gonza, seed.game("Carreras", false, "single", "Racing"), 2);
        seed.owns(gonza, seed.game("Puzzle", false, "single", "Puzzle"), 1);

        mvc.perform(get("/api/v1/me/recommendations").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("SOLO"))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].name").value("RPG favorito"))
                .andExpect(jsonPath("$.items[0].reasons[0]").value("Ya está en tu biblioteca"))
                .andExpect(jsonPath("$.items[0].score").isNumber())
                .andExpect(jsonPath("$.items[0].players[0].displayName").value("Gonza"))
                .andExpect(jsonPath("$.message").doesNotExist());
    }

    @Test
    void everyRecommendationIsRecordedForMeasuringLater() throws Exception {
        long g = seed.game("Juego", false, "single", "RPG");
        seed.owns(gonza, g, 10);

        mvc.perform(get("/api/v1/me/recommendations").header("Authorization", bearer)).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT mode FROM recommendation WHERE requested_by = ?", String.class, gonza))
                .isEqualTo("SOLO");
        assertThat(jdbc.queryForObject("SELECT game_id FROM recommendation_item WHERE rank = 1", Long.class)).isEqualTo(g);
        assertThat(jdbc.queryForObject("SELECT reasons->>0 FROM recommendation_item", String.class))
                .isEqualTo("Ya está en tu biblioteca");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM recommendation_member", Integer.class)).isEqualTo(1);
    }

    @Test
    void anEmptyLibraryGetsAHelpfulMessageInsteadOfAnError() throws Exception {
        mvc.perform(get("/api/v1/me/recommendations").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("Todavía no hay juegos")));
    }

    @Test
    void freeOnlyRecommendsOnlyFreeGames() throws Exception {
        seed.owns(gonza, seed.game("Pago", false, "single", "RPG"), 100);
        seed.game("Gratis", true, "single", "RPG");

        mvc.perform(get("/api/v1/me/recommendations").param("freeOnly", "true").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Gratis"))
                .andExpect(jsonPath("$.items[0].free").value(true));
    }

    @Test
    void softwareAndPlaytestsInTheLibraryAreNeverRecommended() throws Exception {
        seed.owns(gonza, seed.game("Wallpaper Engine", false, "single", "Animation & Modeling", "Casual"), 900);
        seed.owns(gonza, seed.game("Permafrost Playtest", false, "single", "Survival"), 5);
        seed.owns(gonza, seed.game("Juego de verdad", false, "single", "Action"), 5);

        mvc.perform(get("/api/v1/me/recommendations").header("Authorization", bearer))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Juego de verdad"));
    }
}
