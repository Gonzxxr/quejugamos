package com.gonza.quejugamos.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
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
    long brotato;

    @BeforeEach
    void setUp() {
        seed = new CatalogSeeder(jdbc);
        gonza = createUser("Gonza");
        bearer = "Bearer " + tokens.issue(gonza).accessToken();
        long vampire = seed.game("Vampire Survivors", false, "coop", "Action", "Indie");
        seed.tags(vampire, "Roguelike", "Bullet Hell", "Pixel Graphics");
        seed.owns(gonza, vampire, 47);
        brotato = seed.game("Brotato", false, "coop", "Action", "Indie");
        seed.tags(brotato, "Roguelike", "Bullet Hell", "Arena Shooter").price(brotato, 499, 0);
        long manager = seed.game("Football Manager", false, "single", "Simulation", "Sports");
        seed.tags(manager, "Sports", "Management").price(manager, 5999, 0);
        // 1.000 pesos por dolar y 21% de IVA: US$ 4,99 son $ 6.038 y US$ 59,99 son $ 72.588.
        seed.usdArs("1000");
    }

    @Test
    void byDefaultThereAreThreeAndWithALimitThereAreMoreInRankOrder() throws Exception {
        for (int i = 1; i <= 6; i++) {
            long g = seed.game("Roguelike " + i, false, "coop", "Action", "Indie");
            seed.tags(g, "Roguelike", "Bullet Hell").price(g, 299 + i, 0);
        }

        mvc.perform(get("/api/v1/me/recommendations").header("Authorization", bearer))
                .andExpect(jsonPath("$.items.length()").value(3));
        mvc.perform(get("/api/v1/me/recommendations").param("limit", "6").header("Authorization", bearer))
                .andExpect(jsonPath("$.items.length()").value(6))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.nullValue()));

        assertThat(jdbc.queryForObject(
                "SELECT max(rank) FROM recommendation_item WHERE recommendation_id = (SELECT max(id) FROM recommendation)",
                Integer.class)).isEqualTo(6);
    }

    @Test
    void vrOnlyGamesAreNeverRecommended() throws Exception {
        long vr = seed.game("Roguelike VR", false, "single", "Action");
        seed.tags(vr, "Roguelike", "Bullet Hell").price(vr, 199, 0);
        jdbc.update("UPDATE game_mode SET vr_only = true WHERE game_id = ?", vr);

        mvc.perform(get("/api/v1/me/recommendations").param("limit", "10").header("Authorization", bearer))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.not(hasItem("Roguelike VR"))));
    }

    @Test
    void theLimitHasBounds() throws Exception {
        mvc.perform(get("/api/v1/me/recommendations").param("limit", "2").header("Authorization", bearer))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/me/recommendations").param("limit", "49").header("Authorization", bearer))
                .andExpect(status().isBadRequest());
    }

    @Test
    void requiresAToken() throws Exception {
        mvc.perform(get("/api/v1/me/recommendations")).andExpect(status().isUnauthorized());
    }

    @Test
    void recommendsNewGamesLikeTheOnesIPlayWithPricesInDollarsAndPesos() throws Exception {
        mvc.perform(get("/api/v1/me/recommendations").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("SOLO"))
                .andExpect(jsonPath("$.items[0].name").value("Brotato"))
                .andExpect(jsonPath("$.items[0].price.usdCents").value(499))
                .andExpect(jsonPath("$.items[0].price.ars").value(6038))
                .andExpect(jsonPath("$.items[0].price.free").value(false))
                .andExpect(jsonPath("$.items[0].tags[0]").value("Roguelike"))
                .andExpect(jsonPath("$.items[0].reasons").value(hasItem("Parecido a Vampire Survivors (47 horas)")))
                .andExpect(jsonPath("$.items[0].reasons").value(hasItem("US$ 4,99 · ≈ $ 6.038 con impuestos")))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.not(hasItem("Vampire Survivors"))));
    }

    @Test
    void theBudgetInPesosFiltersOutWhatIsTooExpensive() throws Exception {
        mvc.perform(get("/api/v1/me/recommendations").param("maxPriceArs", "10000").header("Authorization", bearer))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Brotato"));
    }

    @Test
    void modeAndFreeOnlyFilters() throws Exception {
        long free = seed.game("Gratis PvP", true, "pvp", "Action");
        seed.tags(free, "FPS");

        mvc.perform(get("/api/v1/me/recommendations").param("mode", "COOP").header("Authorization", bearer))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.contains("Brotato")));
        mvc.perform(get("/api/v1/me/recommendations").param("freeOnly", "true").header("Authorization", bearer))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.contains("Gratis PvP")))
                .andExpect(jsonPath("$.items[0].price.free").value(true))
                .andExpect(jsonPath("$.items[0].price.usdCents").doesNotExist());
    }

    @Test
    void invalidFiltersAreABadRequest() throws Exception {
        mvc.perform(get("/api/v1/me/recommendations").param("maxPriceArs", "-5").header("Authorization", bearer))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/me/recommendations").param("mode", "BATTLE_ROYALE").header("Authorization", bearer))
                .andExpect(status().isBadRequest());
    }

    @Test
    void withoutADollarRateTheBudgetCannotBeAppliedAndTheAppIsTold() throws Exception {
        jdbc.update("DELETE FROM fx_rate");

        mvc.perform(get("/api/v1/me/recommendations").param("maxPriceArs", "100000").header("Authorization", bearer))
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("cotización del dólar")));
    }

    @Test
    void everyRecommendationIsRecordedForMeasuringLater() throws Exception {
        mvc.perform(get("/api/v1/me/recommendations").header("Authorization", bearer)).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT mode FROM recommendation WHERE requested_by = ?", String.class, gonza)).isEqualTo("SOLO");
        assertThat(jdbc.queryForObject("SELECT game_id FROM recommendation_item WHERE rank = 1", Long.class)).isEqualTo(brotato);
        assertThat(jdbc.queryForObject("SELECT reasons->>0 FROM recommendation_item WHERE rank = 1", String.class))
                .isEqualTo("Parecido a Vampire Survivors (47 horas)");
    }

    @Test
    void whenNothingFitsTheAppGetsAnExplanation() throws Exception {
        mvc.perform(get("/api/v1/me/recommendations").param("maxPriceArs", "100").param("mode", "PVP").header("Authorization", bearer))
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.message").value(startsWith("No encontramos juegos nuevos")));
    }

    @Test
    void softwareAndPlaytestsAreNeverRecommended() throws Exception {
        long wallpaper = seed.game("Wallpaper Engine", false, "single", "Animation & Modeling", "Casual");
        seed.price(wallpaper, 399, 0);
        seed.game("Permafrost Playtest", true, "single", "Survival");

        mvc.perform(get("/api/v1/me/recommendations").header("Authorization", bearer))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.not(hasItem("Wallpaper Engine"))))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.not(hasItem("Permafrost Playtest"))));
    }
}
