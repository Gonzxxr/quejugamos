package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.Fixtures.COOP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.game;
import static com.gonza.quejugamos.recommendation.Fixtures.played;
import static com.gonza.quejugamos.recommendation.Fixtures.player;
import static com.gonza.quejugamos.recommendation.Fixtures.priced;
import static com.gonza.quejugamos.recommendation.Fixtures.reviews;
import static com.gonza.quejugamos.recommendation.Fixtures.tags;
import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.recommendation.RecommendationFilters.Mode;
import com.gonza.quejugamos.recommendation.RecommendationFilters.Ownership;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** "Lo tenemos todos" y "Alguno lo tiene" (D-23). */
class OwnershipFilterTest {

    /** Lo tienen los dos y lo jugaron cientos de horas. */
    static final Candidate CLASSIC = priced(game(1, "Clasico", COOP_ONLINE, tags("FPS", "Shooter"), "Action"), 999, 5_000L, 0);
    /** Solo lo tiene Gonza, y casi no lo jugo. */
    static final Candidate GONZAS = priced(game(2, "De Gonza", COOP_ONLINE, tags("FPS", "Tactical"), "Action"), 1999, 10_000L, 0);
    /** Nadie lo tiene: popular y bien puntuado. */
    static final Candidate NEW = reviews(priced(game(3, "Nuevo", COOP_ONLINE, tags("FPS", "Action"), "Action"), 999, 5_000L, 0), 50_000, 1_000);

    static final Player GONZA = player(1, "Gonza", played(CLASSIC, 600), played(GONZAS, 1));
    static final Player JUAN = player(2, "Juan", played(CLASSIC, 300));

    private static List<String> names(Ownership ownership, Long budget) {
        RecommendationFilters f = new RecommendationFilters(Mode.ANY, false, budget, false, Set.of(), ownership);
        return RecommendationEngine.recommend(List.of(GONZA, JUAN), List.of(CLASSIC, GONZAS, NEW), f, 10).stream()
                .map(s -> s.game().name()).toList();
    }

    @Test
    void byDefaultOnlyNewGamesEvenIfEveryoneOwnsTheClassic() {
        assertThat(names(Ownership.NEW, null)).containsExactlyInAnyOrder("De Gonza", "Nuevo");
    }

    @Test
    void everyoneOwnsItBringsWhatAllHaveEvenIfTheyPlayedItALot() {
        assertThat(names(Ownership.ALL_OWN, null)).containsExactly("Clasico");
    }

    @Test
    void everyoneOwnsItIgnoresTheBudgetBecauseNobodyBuysAnything() {
        assertThat(names(Ownership.ALL_OWN, 0L)).containsExactly("Clasico");
    }

    @Test
    void someoneOwnsItAddsWhatOneHasIfTheOthersCanBuyIt() {
        assertThat(names(Ownership.SOME_OWN, null)).containsExactlyInAnyOrder("Clasico", "De Gonza");
        // A Juan no le alcanza para "De Gonza" ($10.000), pero el clasico lo tienen los dos.
        assertThat(names(Ownership.SOME_OWN, 8_000L)).containsExactly("Clasico");
    }

    @Test
    void aGameEveryonePlayedALotSaysSoInsteadOfBarelyPlayed() {
        RecommendationFilters f = new RecommendationFilters(Mode.ANY, false, null, false, Set.of(), Ownership.ALL_OWN);
        ScoredGame pick = RecommendationEngine.recommend(List.of(GONZA, JUAN), List.of(CLASSIC), f, 1).get(0);
        assertThat(pick.reasons()).contains("Lo tienen todos: se puede jugar ya")
                .noneMatch(r -> r.contains("casi no"));
    }

    @Test
    void soloSaysHowMuchYouPlayedIt() {
        RecommendationFilters f = new RecommendationFilters(Mode.ANY, false, null, false, Set.of(), Ownership.ALL_OWN);
        ScoredGame pick = RecommendationEngine.recommend(List.of(GONZA), List.of(CLASSIC), f, 1).get(0);
        assertThat(pick.reasons()).contains("Ya lo tenés: le dedicaste 600 horas");
    }

    private static List<String> soloNames(Ownership ownership, boolean freeOnly) {
        RecommendationFilters f = new RecommendationFilters(Mode.ANY, freeOnly, null, false, Set.of(), ownership);
        return RecommendationEngine.recommend(List.of(GONZA), List.of(CLASSIC, GONZAS, NEW), f, 10).stream()
                .map(s -> s.game().name()).toList();
    }

    /** Pedido de Gonza (17 dic): jugando solo, "Nuevos" son los que no tenés; los que casi no jugaste van a "Ya los tengo". */
    @Test
    void soloNewLeavesOutWhatYouOwnEvenIfYouBarelyPlayedIt() {
        assertThat(soloNames(Ownership.NEW, false)).containsExactly("Nuevo");
    }

    /** El caso del bug: con "Solo gratis" lo que ya tenés pasaba porque no se paga, y llenaba "Nuevos". */
    @Test
    void soloNewWithFreeOnlyDoesNotFillUpWithYourOwnLibrary() {
        assertThat(soloNames(Ownership.NEW, true)).isEmpty();
    }

    @Test
    void soloWhatYouBarelyPlayedShowsUpInAlreadyOwned() {
        assertThat(soloNames(Ownership.ALL_OWN, false)).containsExactlyInAnyOrder("Clasico", "De Gonza");
        RecommendationFilters f = new RecommendationFilters(Mode.ANY, false, null, false, Set.of(), Ownership.ALL_OWN);
        ScoredGame pick = RecommendationEngine.recommend(List.of(GONZA), List.of(GONZAS), f, 1).get(0);
        assertThat(pick.reasons()).contains("Ya lo tenés y casi no lo jugaste");
    }
}
