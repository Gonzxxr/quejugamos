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

    @Autowired
    com.gonza.quejugamos.hardware.RequirementTiers requirementTiers;

    private void myPc(String gpu, String cpu, int ramMb) throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/me/hardware")
                .header("Authorization", bearer).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"gpus\":[\"" + gpu + "\"],\"cpu\":\"" + cpu + "\",\"ramMb\":" + ramMb + "}"))
                .andExpect(status().isOk());
    }

    @Test
    void withThePcLoadedEachGameSaysWhetherItRunsAndRunsOnlyHidesWhatDoesNot() throws Exception {
        seed.requirements(brotato, "Intel HD Graphics 4000", "Intel Core 2 Duo", 2048);
        long heavy = seed.game("Pesado", false, "coop", "Action", "Indie");
        seed.tags(heavy, "Roguelike", "Bullet Hell").price(heavy, 999, 0).requirements(heavy, "NVIDIA GeForce RTX 3070", "Intel Core i7-12700", 16384);
        requirementTiers.refreshOutdated();
        myPc("NVIDIA GeForce GTX 960/PCIe/SSE2", "Intel(R) Core(TM) i5-4460 CPU @ 3.20GHz", 8192);

        String body = mvc.perform(get("/api/v1/me/recommendations").param("limit", "10").header("Authorization", bearer))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        com.fasterxml.jackson.databind.JsonNode items = new com.fasterxml.jackson.databind.ObjectMapper().readTree(body).get("items");
        com.fasterxml.jackson.databind.JsonNode brotatoItem = null, heavyItem = null;
        for (com.fasterxml.jackson.databind.JsonNode it : items) {
            if (it.get("name").asText().equals("Brotato")) brotatoItem = it;
            if (it.get("name").asText().equals("Pesado")) heavyItem = it;
        }
        assertThat(brotatoItem.get("hardware").get(0).get("fit").asText()).isEqualTo("RUNS");
        assertThat(heavyItem).as("lo que no corre se muestra con aviso").isNotNull();
        assertThat(heavyItem.get("hardware").get(0).get("fit").asText()).isEqualTo("NO");
        assertThat(heavyItem.get("reasons").toString()).contains("Tu PC no llega: pide RTX 3070 y tenés GTX 960");

        mvc.perform(get("/api/v1/me/recommendations").param("limit", "10").param("runsOnly", "true").header("Authorization", bearer))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.not(hasItem("Pesado"))))
                .andExpect(jsonPath("$.items[*].name").value(hasItem("Brotato")));
    }

    @Test
    void withoutThePcThereIsNoVerdict() throws Exception {
        seed.requirements(brotato, "GTX 1060", null, null);
        requirementTiers.refreshOutdated();

        mvc.perform(get("/api/v1/me/recommendations").header("Authorization", bearer))
                .andExpect(jsonPath("$.items[0].hardware.length()").value(0));
    }

    /** Otra persona que juega roguelikes (como Gonza), abrio un juego desde la app y lo jugo estos minutos. */
    private void someoneAlikeLoved(String name, long game, int minutes) {
        long user = createUser(name);
        long vampire = jdbc.queryForObject("SELECT id FROM game WHERE name = 'Vampire Survivors'", Long.class);
        seed.owns(user, vampire, 30);
        long rec = jdbc.queryForObject("INSERT INTO recommendation (requested_by, mode) VALUES (?, 'SOLO') RETURNING id", Long.class, user);
        jdbc.update("INSERT INTO recommendation_item (recommendation_id, rank, game_id, score, reasons) VALUES (?, 1, ?, 0.5, '[]')", rec, game);
        jdbc.update("INSERT INTO game_acceptance (recommendation_id, game_id, user_id, kind, accepted_at) VALUES (?, ?, ?, 'OPENED', now() - interval '3 days')",
                rec, game, user);
        jdbc.update("INSERT INTO playtime_snapshot (user_id, game_id, taken_on, playtime_minutes) VALUES (?, ?, current_date, ?)", user, game, minutes);
    }

    @Test
    void whenThreeAlikePeopleLovedAGameItSaysSoWithoutNames() throws Exception {
        someoneAlikeLoved("Ana", brotato, 150);
        someoneAlikeLoved("Beto", brotato, 200);

        mvc.perform(get("/api/v1/me/recommendations").header("Authorization", bearer))
                .andExpect(jsonPath("$.items[0].reasons").value(org.hamcrest.Matchers.not(hasItem(startsWith("A 2 jugadores")))));

        someoneAlikeLoved("Caro", brotato, 130);

        mvc.perform(get("/api/v1/me/recommendations").header("Authorization", bearer))
                .andExpect(jsonPath("$.items[0].name").value("Brotato"))
                .andExpect(jsonPath("$.items[0].reasons").value(hasItem("A 3 jugadores con gustos parecidos a los tuyos les encantó")));
    }

    @Test
    void openingWithoutPlayingIsNotEvidence() throws Exception {
        someoneAlikeLoved("Ana", brotato, 30);
        someoneAlikeLoved("Beto", brotato, 60);
        someoneAlikeLoved("Caro", brotato, 90);

        mvc.perform(get("/api/v1/me/recommendations").header("Authorization", bearer))
                .andExpect(jsonPath("$.items[0].reasons").value(org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("gustos parecidos")))));
    }

    @Test
    void stylesFilterByStrongCommunityTags() throws Exception {
        long farm = seed.game("Granjita", false, "coop", "Simulation");
        seed.tags(farm, "Farming Sim", "Cozy", "Pixel Graphics").price(farm, 999, 0);

        mvc.perform(get("/api/v1/me/recommendations").param("styles", "FARMING").header("Authorization", bearer))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.contains("Granjita")));
        mvc.perform(get("/api/v1/me/recommendations").param("styles", "FARMING,ROGUELIKE").param("limit", "10").header("Authorization", bearer))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.not(hasItem("Football Manager"))));
        mvc.perform(get("/api/v1/me/recommendations").param("styles", "NO_EXISTE").header("Authorization", bearer))
                .andExpect(status().isBadRequest());
    }

    @Test
    void fromYourLibraryBringsWhatYouAlreadyPlayedAndNothingToBuy() throws Exception {
        // Vampire Survivors (47 horas) no es nuevo: por defecto no aparece; desde la biblioteca, si.
        mvc.perform(get("/api/v1/me/recommendations").param("limit", "10").header("Authorization", bearer))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.not(hasItem("Vampire Survivors"))));
        mvc.perform(get("/api/v1/me/recommendations").param("ownership", "ALL_OWN").param("limit", "10").header("Authorization", bearer))
                .andExpect(jsonPath("$.items[*].name").value(org.hamcrest.Matchers.contains("Vampire Survivors")))
                .andExpect(jsonPath("$.items[0].reasons").value(hasItem("Ya lo tenés: le dedicaste 47 horas")));
        mvc.perform(get("/api/v1/me/recommendations").param("ownership", "TODO").header("Authorization", bearer))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theListOfStylesHasSpanishNames() throws Exception {
        mvc.perform(get("/api/v1/styles").header("Authorization", bearer))
                .andExpect(jsonPath("$[?(@.id == 'FARMING')].label").value(hasItem("Granja")))
                .andExpect(jsonPath("$.length()").value(Style.values().length));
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
