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

    private List<String> candidates(List<Long> users) {
        return data.loadCandidates(users, "AR").stream().map(Candidate::name).sorted().toList();
    }

    @Test
    void playersComeWithGenresTagsNamesAndHours() {
        long vs = seed.game("Vampire Survivors", false, "coop", "Action", "Indie");
        seed.tags(vs, "Roguelike", "Bullet Hell");
        seed.owns(gonza, vs, 47);

        Player p = data.loadPlayers(List.of(gonza)).get(0);

        OwnedGameStats own = p.library().get(vs);
        assertThat(own.name()).isEqualTo("Vampire Survivors");
        assertThat(own.minutes()).isEqualTo(47 * 60);
        assertThat(own.genres()).containsExactlyInAnyOrder("Action", "Indie");
        assertThat(own.tags().weights()).containsOnlyKeys("Roguelike", "Bullet Hell");
        assertThat(p.taste().tagWeight("Roguelike")).isEqualTo(1.0);
    }

    @Test
    void playersComeBackInTheRequestedOrderAndUnknownIdsAreSkipped() {
        assertThat(data.loadPlayers(List.of(juan, 9999L, gonza))).extracting(Player::displayName).containsExactly("Juan", "Gonza");
        assertThat(data.loadPlayers(List.of(juan)).get(0).library()).isEmpty();
    }

    @Test
    void popularGamesNobodyOwnsAreCandidates() {
        seed.game("Popular", false, "coop", "Action");

        assertThat(candidates(List.of(gonza))).containsExactly("Popular");
    }

    @Test
    void gamesSomeonePlayedMoreThanTwoHoursAreNotCandidatesButBarelyPlayedOnesAre() {
        long played = seed.game("Jugado", false, "coop", "Action");
        long barely = seed.game("Apenas", false, "coop", "Action");
        seed.owns(juan, played, 3);
        seed.ownsMinutes(gonza, barely, 90);

        assertThat(candidates(List.of(gonza, juan))).containsExactly("Apenas");
        assertThat(candidates(List.of(gonza))).containsExactly("Apenas", "Jugado");
    }

    @Test
    void ownedGamesAreCandidatesEvenIfTheyAreNotPopular() {
        long obscure = seed.game("Oscuro", false, "single", "Action");
        jdbc.update("UPDATE game SET owners_estimate = NULL WHERE id = ?", obscure);
        seed.ownsMinutes(gonza, obscure, 0);

        assertThat(candidates(List.of(gonza))).containsExactly("Oscuro");
        assertThat(candidates(List.of(juan))).isEmpty();
    }

    @Test
    void onlyTheMostPopularEnterFromTheCatalog() {
        for (int i = 0; i < RecommendationData.POPULAR_LIMIT + 10; i++) {
            long id = seed.game("Juego " + i, false, "single", "Action");
            seed.owners(id, 1000 + i);
        }

        List<String> names = candidates(List.of(gonza));

        assertThat(names).hasSize(RecommendationData.POPULAR_LIMIT).doesNotContain("Juego 0", "Juego 9");
    }

    @Test
    void candidatesCarryTagsPricesAndReviews() {
        long g = seed.game("Con todo", false, "single,coop", "Action", "RPG");
        seed.tags(g, "Roguelike", "Co-op", "Bullet Hell").price(g, 499, 20).reviews(g, 900, 100);
        jdbc.update("UPDATE game_mode SET vr_only = true WHERE game_id = ?", g);

        Candidate c = data.loadCandidates(List.of(gonza), "AR").get(0);

        assertThat(c.genres()).containsExactlyInAnyOrder("Action", "RPG");
        // "Co-op" dice como se juega, no que tipo de juego es: no cuenta como gusto.
        assertThat(c.tags().weights().keySet()).containsExactly("Roguelike", "Bullet Hell");
        assertThat(c.modes().vrOnly()).isTrue();
        assertThat(c.priceUsdCents()).isEqualTo(499);
        assertThat(c.discountPercent()).isEqualTo(20);
        assertThat(c.priceArs()).isNull();
        assertThat(c.positiveReviews()).isEqualTo(900);
        assertThat(c.modes().coopOnline()).isTrue();
    }

    @Test
    void pricesFromAnotherRegionAreIgnored() {
        long g = seed.game("Juego", false, "single", "Action");
        jdbc.update("INSERT INTO price_current (game_id, region, final_usd_cents, initial_usd_cents) VALUES (?, 'BR', 100, 100)", g);

        assertThat(data.loadCandidates(List.of(gonza), "AR").get(0).priceUsdCents()).isNull();
    }

    @Test
    void gamesWithoutAFichaOrThatAreNotGamesAreNotCandidates() {
        long pending = jdbc.queryForObject("INSERT INTO game (name, owners_estimate) VALUES ('Sin ficha', 5000000) RETURNING id", Long.class);
        long dlc = seed.game("Un DLC", false, "single", "Action");
        jdbc.update("UPDATE game SET kind = 'DLC' WHERE id = ?", dlc);
        seed.ownsMinutes(gonza, pending, 0);

        assertThat(candidates(List.of(gonza))).isEmpty();
    }
}
