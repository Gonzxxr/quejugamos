package com.gonza.quejugamos.favorites;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gonza.quejugamos.auth.TokenService;
import com.gonza.quejugamos.support.CatalogSeeder;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@AutoConfigureMockMvc
class FavoritesEndpointsTest extends IntegrationTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    TokenService tokens;

    @Autowired
    FavoritesService service;

    CatalogSeeder seed;
    long gonza;
    String bearer;
    long stardew;
    long farm2;
    long farm3;

    @BeforeEach
    void setUp() {
        seed = new CatalogSeeder(jdbc);
        gonza = createUser("Gonza");
        bearer = "Bearer " + tokens.issue(gonza).accessToken();
        stardew = game("Stardew Valley", "Farming", "Cozy");
        farm2 = game("Graveyard Keeper", "Farming", "Cozy");
        farm3 = game("My Time at Portia", "Farming", "Cozy");
    }

    private long game(String name, String... tags) {
        long id = seed.game(name, true, "single", "Indie");
        seed.tags(id, tags);
        jdbc.update("UPDATE game SET cover_url = 'https://x/' || id WHERE id = ?", id);
        return id;
    }

    private ResultActions save(Long... ids) throws Exception {
        return mvc.perform(put("/api/v1/me/favorites").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"gameIds\":" + Arrays.stream(ids).map(String::valueOf).collect(Collectors.joining(",", "[", "]")) + "}"));
    }

    private ResultActions read(String path) throws Exception {
        return mvc.perform(get(path).header("Authorization", bearer));
    }

    private int saved() {
        return jdbc.queryForObject("SELECT count(*) FROM user_favorite_game WHERE user_id = ?", Integer.class, gonza);
    }

    @Test
    void savesReplacesAndClearsTheList() throws Exception {
        read("/api/v1/me/favorites").andExpect(jsonPath("$.needed").value(true)).andExpect(jsonPath("$.games.length()").value(0));

        save(stardew, farm2, farm3, farm3).andExpect(status().isOk())
                .andExpect(jsonPath("$.games[*].name", contains("Graveyard Keeper", "My Time at Portia", "Stardew Valley")));

        long hades = game("Hades", "Roguelike");
        save(stardew, farm2, hades).andExpect(status().isOk());
        read("/api/v1/me/favorites").andExpect(jsonPath("$.games[*].name", contains("Graveyard Keeper", "Hades", "Stardew Valley")));

        save().andExpect(status().isOk());
        assertThat(saved()).isZero();
    }

    @Test
    void rejectsTooFewTooManyUnknownOrSoftwareAndKeepsWhatWasThere() throws Exception {
        save(stardew, farm2, farm3).andExpect(status().isOk());

        save(stardew, farm2).andExpect(status().isBadRequest());
        save(stardew, stardew, stardew).andExpect(status().isBadRequest());
        save(LongStream.range(0, 11).mapToObj(i -> game("J" + i, "Puzzle")).toArray(Long[]::new)).andExpect(status().isBadRequest());
        save(stardew, farm2, 999_999L).andExpect(status().isBadRequest());
        long wallpaper = seed.game("Wallpaper Engine", false, "single", "Utilities");
        save(stardew, farm2, wallpaper).andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/me/favorites").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        assertThat(saved()).isEqualTo(3);
    }

    @Test
    void isNeededOnlyWithoutAnyHours() throws Exception {
        seed.owns(gonza, stardew, 0);
        read("/api/v1/me/favorites").andExpect(jsonPath("$.needed").value(true));

        seed.ownsMinutes(gonza, farm2, 5);
        read("/api/v1/me/favorites").andExpect(jsonPath("$.needed").value(false)).andExpect(jsonPath("$.active").value(true));

        for (int i = 0; i < 3; i++) {
            seed.owns(gonza, game("Jugado " + i, "Puzzle"), 10);
        }
        read("/api/v1/me/favorites").andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void searchFindsByNameStartingFirstAndTreatsWildcardsAsText() throws Exception {
        long valley = game("Valley", "Exploration");
        seed.owners(valley, 10);
        game("100% Orange Juice", "Board Game");
        seed.game("Valley Tool", false, "single", "Utilities");

        read("/api/v1/games/search?q=vALLey").andExpect(jsonPath("$[*].name", contains("Valley", "Stardew Valley")));
        mvc.perform(get("/api/v1/games/search").param("q", "0%").header("Authorization", bearer))
                .andExpect(jsonPath("$[*].name", contains("100% Orange Juice")));
        mvc.perform(get("/api/v1/games/search").param("q", "__").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/v1/games/search").param("q", "a\\").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        read("/api/v1/games/search?q=a").andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/games/search?q=valley")).andExpect(status().isUnauthorized());
    }

    @Test
    void suggestionsAreKnownGamesOfDifferentKinds() throws Exception {
        long farm4 = game("Cuarta granja", "Crafting", "Farming");
        long hades = game("Hades", "Roguelike");
        seed.reviews(farm4, 9_000, 0).reviews(hades, 10, 0);
        seed.game("Sin tapa ni tags", false, "single", "Indie");

        // Cuatro granjas: entran las tres mas conocidas, aunque la cuarta tenga otro tag principal.
        read("/api/v1/games/suggestions").andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", contains("Stardew Valley", "Graveyard Keeper", "My Time at Portia", "Hades")));

        for (int i = 0; i < 40; i++) {
            game("Juego " + i, "Tag " + i);
        }
        assertThat(service.suggestions()).hasSize(FavoritesService.SUGGESTIONS);
    }

    @Test
    void theRecommendationsChangeRightAfterChoosing() throws Exception {
        long farm = game("Granja nueva", "Farming", "Cozy");
        long shooter = game("Shooter nuevo", "FPS", "Gore");
        seed.reviews(shooter, 900_000, 1_000);
        read("/api/v1/me/recommendations").andExpect(jsonPath("$.items[0].name").value("Shooter nuevo"));

        save(stardew, farm2, farm3).andExpect(status().isOk());

        read("/api/v1/me/recommendations").andExpect(jsonPath("$.items[0].gameId").value(farm))
                .andExpect(jsonPath("$.items[0].reasons", hasItem("Tiene lo que te gusta: Farming, Cozy")))
                .andExpect(jsonPath("$.items[0].reasons", hasItem(startsWith("Porque te gusta "))))
                .andExpect(jsonPath("$.items[0].ownedBy.length()").value(0))
                .andExpect(jsonPath("$.items[*].name", not(hasItem("Stardew Valley"))));
    }
}
