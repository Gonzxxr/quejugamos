package com.gonza.quejugamos.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.support.CatalogSeeder;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class RecommendationDataTest extends IntegrationTestBase {

    @Autowired
    RecommendationData data;

    CatalogSeeder seed;
    long gonza;
    long juan;

    @BeforeEach
    void setUp() {
        seed = new CatalogSeeder(jdbc);
        gonza = createUser("Gonza");
        juan = createUser("Juan");
    }

    private List<String> candidateNames(List<Long> users, boolean freeOnly) {
        return data.loadCandidates(users, freeOnly).stream().map(Candidate::name).sorted().toList();
    }

    @Test
    void playersComeWithTheirLibraryGenresAndHours() {
        long cs = seed.game("CS2", true, "multi", "Action", "FPS");
        seed.owns(gonza, cs, 655);

        Player p = data.loadPlayers(List.of(gonza)).get(0);

        assertThat(p.displayName()).isEqualTo("Gonza");
        assertThat(p.library().get(cs).minutes()).isEqualTo(655 * 60);
        assertThat(p.library().get(cs).genres()).containsExactlyInAnyOrder("Action", "FPS");
        assertThat(p.taste().weight("Action")).isEqualTo(1.0);
    }

    @Test
    void aPlayerWithAnEmptyLibraryStillLoads() {
        Player p = data.loadPlayers(List.of(juan)).get(0);

        assertThat(p.library()).isEmpty();
        assertThat(p.taste().isEmpty()).isTrue();
    }

    @Test
    void playersComeBackInTheRequestedOrderAndUnknownIdsAreSkipped() {
        assertThat(data.loadPlayers(List.of(juan, 9999L, gonza))).extracting(Player::displayName).containsExactly("Juan", "Gonza");
    }

    @Test
    void candidatesAreGamesEveryoneOwnsPlusFreeOnes() {
        long shared = seed.game("Compartido", false, "coop", "Action");
        long onlyMine = seed.game("Solo mio", false, "coop", "Action");
        seed.game("Gratis", true, "pvp", "Action");
        seed.owns(gonza, shared, 10);
        seed.owns(juan, shared, 5);
        seed.owns(gonza, onlyMine, 10);

        assertThat(candidateNames(List.of(gonza, juan), false)).containsExactly("Compartido", "Gratis");
        assertThat(candidateNames(List.of(gonza), false)).containsExactly("Compartido", "Gratis", "Solo mio");
    }

    @Test
    void freeOnlyLeavesOutPaidGamesEvenIfOwned() {
        long paid = seed.game("Pago", false, "coop", "Action");
        seed.game("Gratis", true, "coop", "Action");
        seed.owns(gonza, paid, 10);

        assertThat(candidateNames(List.of(gonza), true)).containsExactly("Gratis");
    }

    @Test
    void gamesWithoutAFichaAreNotCandidates() {
        long pending = jdbc.queryForObject("INSERT INTO game (name) VALUES ('Sin ficha') RETURNING id", Long.class);
        seed.owns(gonza, pending, 10);

        assertThat(candidateNames(List.of(gonza), false)).isEmpty();
    }

    @Test
    void nonGamesAreNotCandidates() {
        long dlc = seed.game("Un DLC", false, "single", "Action");
        jdbc.update("UPDATE game SET kind = 'DLC' WHERE id = ?", dlc);
        seed.owns(gonza, dlc, 10);

        assertThat(candidateNames(List.of(gonza), false)).isEmpty();
    }

    @Test
    void candidatesCarryGenresAndModes() {
        long g = seed.game("Coop", false, "single,coop", "Action", "RPG");
        seed.owns(gonza, g, 1);

        Candidate c = data.loadCandidates(List.of(gonza), false).get(0);

        assertThat(c.genres()).containsExactlyInAnyOrder("Action", "RPG");
        assertThat(c.modes().singleplayer()).isTrue();
        assertThat(c.modes().coopOnline()).isTrue();
        assertThat(c.modes().pvp()).isFalse();
    }

    @Test
    void freeDiscoveryIsCappedAndPrefersPopularGames() {
        for (int i = 0; i < RecommendationData.FREE_DISCOVERY_LIMIT + 20; i++) {
            seed.game("Gratis " + i, true, "pvp", "Action");
        }
        long popular = seed.game("Gratis popular", true, "pvp", "Action");
        seed.owns(juan, popular, 1);
        seed.refreshPopularity();

        List<String> names = candidateNames(List.of(gonza), false);

        assertThat(names).hasSize(RecommendationData.FREE_DISCOVERY_LIMIT).contains("Gratis popular");
    }
}
