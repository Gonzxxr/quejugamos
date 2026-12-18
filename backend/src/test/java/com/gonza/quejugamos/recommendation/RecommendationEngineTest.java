package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.Fixtures.COOP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.MULTI;
import static com.gonza.quejugamos.recommendation.Fixtures.PVP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.SINGLE;
import static com.gonza.quejugamos.recommendation.Fixtures.free;
import static com.gonza.quejugamos.recommendation.Fixtures.game;
import static com.gonza.quejugamos.recommendation.Fixtures.played;
import static com.gonza.quejugamos.recommendation.Fixtures.playedMinutes;
import static com.gonza.quejugamos.recommendation.Fixtures.player;
import static com.gonza.quejugamos.recommendation.Fixtures.priced;
import static com.gonza.quejugamos.recommendation.Fixtures.reviews;
import static com.gonza.quejugamos.recommendation.Fixtures.tags;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gonza.quejugamos.recommendation.RecommendationFilters.Mode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RecommendationEngineTest {

    // Lo que Gonza ya jugo (no se recomienda, define el gusto).
    static final Candidate VAMPIRE = game(100, "Vampire Survivors", COOP_ONLINE, tags("Roguelike", "Bullet Hell", "Pixel Graphics"), "Action", "Indie");
    static final Candidate CS2 = game(101, "Counter-Strike 2", PVP_ONLINE, tags("FPS", "Shooter", "Competitive"), "Action");

    // Juegos nuevos.
    static final Candidate BROTATO = game(1, "Brotato", COOP_ONLINE, tags("Roguelike", "Bullet Hell", "Arena Shooter"), "Action", "Indie");
    static final Candidate MANAGER = game(2, "Football Manager", SINGLE, tags("Sports", "Management", "Simulation"), "Simulation", "Sports");
    static final Candidate VALORANT_LIKE = free(3, "Shooter gratis", PVP_ONLINE, tags("FPS", "Shooter", "Tactical"), "Action");

    static final Player GONZA = player(1, "Gonza", played(VAMPIRE, 47), played(CS2, 655));

    private static List<ScoredGame> solo(List<Candidate> candidates, RecommendationFilters f) {
        return RecommendationEngine.recommend(List.of(GONZA), candidates, f, 3);
    }

    private static List<String> names(List<ScoredGame> games) {
        return games.stream().map(g -> g.game().name()).toList();
    }

    // --- que se recomienda ---

    @Test
    void recommendsNewGamesSimilarToWhatIPlay() {
        List<ScoredGame> result = solo(List.of(MANAGER, BROTATO, VALORANT_LIKE), RecommendationFilters.NONE);

        assertThat(names(result).get(2)).isEqualTo("Football Manager");
        assertThat(names(result)).containsExactlyInAnyOrder("Brotato", "Shooter gratis", "Football Manager");
        assertThat(result.get(0).score()).isGreaterThan(result.get(2).score());
    }

    @Test
    void aGameWithoutTagsDoesNotBeatOneThatMatchesMyTags() {
        // Caso real (14 dic 2026): con las tags todavia sin cargar, un juego de accion sin tags sacaba afinidad 1,0
        // (solo generos) y le ganaba a uno con tags parecidos, que se mide en otra escala (70% tags + 30% generos).
        Candidate untagged = game(4, "Accion sin tags", PVP_ONLINE, tags(), "Action");

        List<ScoredGame> result = solo(List.of(untagged, BROTATO), RecommendationFilters.NONE);

        assertThat(names(result).get(0)).isEqualTo("Brotato");
        assertThat(result.get(1).playerScores().get(1L)).isLessThan(result.get(0).playerScores().get(1L));
    }

    @Test
    void withoutAnyTagsGenresAloneStillRankGames() {
        Candidate shooter = game(5, "Shooter", PVP_ONLINE, tags(), "Action");
        Player noTags = player(9, "Sin tags", played(game(200, "Jugado", PVP_ONLINE, tags(), "Action"), 10));

        List<ScoredGame> result = RecommendationEngine.recommend(List.of(noTags), List.of(MANAGER, shooter), RecommendationFilters.NONE, 2);

        assertThat(names(result).get(0)).isEqualTo("Shooter");
    }

    @Test
    void sharingARareTagCountsMoreThanSharingACommonOne() {
        // Juego lo que tiene "Action" (comun) y "Roguelike" (raro) por igual.
        TagRarity rarity = TagRarity.of(Map.of("Action", 1500, "Roguelike", 100, "Sports", 300), 3000);
        Candidate played = game(200, "Jugado", SINGLE, tags("Action", "Roguelike").weighted(rarity), "Action");
        Candidate rareMatch = game(201, "Comparte lo raro", SINGLE, tags("Roguelike", "Sports").weighted(rarity), "Action");
        Candidate commonMatch = game(202, "Comparte lo comun", SINGLE, tags("Action", "Sports").weighted(rarity), "Action");
        Player me = player(1, "Gonza", played(played, 50));

        List<ScoredGame> result = RecommendationEngine.recommend(List.of(me), List.of(commonMatch, rareMatch), RecommendationFilters.NONE, 2);

        assertThat(result.get(0).game().name()).isEqualTo("Comparte lo raro");
    }

    @Test
    void favouriteTagReasonsNeverListHowYouPlay() {
        Candidate played = game(200, "Jugado", COOP_ONLINE, TagVector.fromVotes(Map.of("Multiplayer", 1000, "Roguelike", 900)), "Action");
        Candidate c = game(201, "Nuevo", COOP_ONLINE, TagVector.fromVotes(Map.of("Multiplayer", 1000, "Roguelike", 900)), "Action");

        ScoredGame s = RecommendationEngine.recommend(List.of(player(1, "Gonza", played(played, 50))), List.of(c), RecommendationFilters.NONE, 1).get(0);

        assertThat(s.reasons()).anyMatch(r -> r.startsWith("Tiene lo que más jugás: ") && r.contains("Roguelike"));
        assertThat(s.reasons()).noneMatch(r -> r.contains("Multiplayer"));
    }

    @Test
    void explainsWhichPlayedGameItResembles() {
        ScoredGame brotato = solo(List.of(BROTATO), RecommendationFilters.NONE).get(0);

        assertThat(brotato.reasons()).contains("Parecido a Vampire Survivors (47 horas)");
        assertThat(brotato.reasons()).anyMatch(r -> r.startsWith("Tiene lo que más jugás: ") && r.contains("Roguelike"));
    }

    @Test
    void gamesIAlreadyPlayedAreNotRecommended() {
        assertThat(solo(List.of(VAMPIRE, CS2, BROTATO), RecommendationFilters.NONE)).extracting(g -> g.game().name())
                .containsExactly("Brotato");
    }

    @Test
    void aGameIOwnButBarelyPlayedIsNotNewWhenPlayingSolo() {
        Player me = player(1, "Gonza", played(VAMPIRE, 47), playedMinutes(BROTATO, 30));

        // Solo, "Nuevos" son los que no tenés; este aparece en "Ya los tengo" (OwnershipFilterTest).
        assertThat(RecommendationEngine.recommend(List.of(me), List.of(BROTATO),
                new RecommendationFilters(Mode.ANY, true, 0L), 3)).isEmpty();
    }

    @Test
    void moreThanTwoHoursIsNoLongerNew() {
        Player me = player(1, "Gonza", played(VAMPIRE, 47), playedMinutes(BROTATO, 121));

        assertThat(RecommendationEngine.recommend(List.of(me), List.of(BROTATO), RecommendationFilters.NONE, 3)).isEmpty();
    }

    @Test
    void poorlyReviewedOrObscureGamesNobodyOwnsAreLeftOut() {
        Candidate fewReviews = reviews(game(10, "Pocas resenas", SINGLE, tags("Roguelike"), "Action"), 90, 10);
        Candidate badReviews = reviews(game(11, "Mal valorado", SINGLE, tags("Roguelike"), "Action"), 4000, 6000);

        assertThat(solo(List.of(fewReviews, badReviews), RecommendationFilters.NONE)).isEmpty();
    }

    @Test
    void anOwnedGameDoesNotNeedReviewsToBeSuggested() {
        // En grupo: solo, lo que ya tenés no entra en "Nuevos".
        Candidate obscure = reviews(game(10, "Joya escondida", Fixtures.COOP_ONLINE, tags("Roguelike"), "Action"), 0, 0);
        Player me = player(1, "Gonza", played(VAMPIRE, 47), playedMinutes(obscure, 0));
        Player friend = player(2, "Juan", played(VAMPIRE, 10), playedMinutes(obscure, 30));

        assertThat(RecommendationEngine.recommend(List.of(me, friend), List.of(obscure), RecommendationFilters.NONE, 3)).hasSize(1);
    }

    // --- presupuesto ---

    @Test
    void theBudgetIsInPesosWithTaxes() {
        Candidate cheap = priced(BROTATO, 499, 13_000L, 0);
        Candidate expensive = priced(game(5, "Caro", COOP_ONLINE, tags("Roguelike"), "Action"), 6999, 180_000L, 0);

        List<ScoredGame> result = solo(List.of(cheap, expensive), new RecommendationFilters(Mode.ANY, false, 20_000L));

        assertThat(names(result)).containsExactly("Brotato");
    }

    @Test
    void freeGamesAlwaysFitTheBudget() {
        assertThat(solo(List.of(VALORANT_LIKE), new RecommendationFilters(Mode.ANY, false, 0L))).hasSize(1);
    }

    @Test
    void freeOnlyLeavesOutPaidGames() {
        assertThat(names(solo(List.of(BROTATO, VALORANT_LIKE), new RecommendationFilters(Mode.ANY, true, null))))
                .containsExactly("Shooter gratis");
    }

    @Test
    void aPaidGameWithUnknownPriceIsNotRecommendedBecauseWeCannotSayWhatItCosts() {
        Candidate noPrice = new Candidate(7, "Sin precio", false, null, null, java.util.Set.of("Action"),
                tags("Roguelike"), COOP_ONLINE, null, null, null, 9500, 500);

        assertThat(solo(List.of(noPrice), RecommendationFilters.NONE)).isEmpty();
    }

    @Test
    void withABudgetButNoPesoPriceThePaidGameIsLeftOut() {
        Candidate noArs = priced(BROTATO, 499, null, 0);

        assertThat(solo(List.of(noArs), new RecommendationFilters(Mode.ANY, false, 50_000L))).isEmpty();
        assertThat(solo(List.of(noArs), RecommendationFilters.NONE)).hasSize(1);
    }

    @Test
    void inAGroupOnlyThoseWhoDoNotOwnItNeedToAffordIt() {
        Candidate game = priced(BROTATO, 1999, 50_000L, 0);
        Player juan = player(2, "Juan", played(VAMPIRE, 10), playedMinutes(game, 0));
        Player pedro = player(3, "Pedro", played(VAMPIRE, 10));
        RecommendationFilters budget = new RecommendationFilters(Mode.ANY, false, 40_000L);

        // Pedro no lo tiene y cuesta mas que el presupuesto: no entra.
        assertThat(RecommendationEngine.recommend(List.of(juan, pedro), List.of(game), budget, 3)).isEmpty();
        // Si Pedro tambien lo tiene, nadie paga: entra.
        Player pedroOwns = player(3, "Pedro", played(VAMPIRE, 10), playedMinutes(game, 0));
        assertThat(RecommendationEngine.recommend(List.of(juan, pedroOwns), List.of(game), budget, 3)).hasSize(1);
    }

    @Test
    void priceReasonsShowDollarsPesosAndSales() {
        Candidate onSale = priced(BROTATO, 499, 12_700L, 50);

        List<String> reasons = solo(List.of(onSale), RecommendationFilters.NONE).get(0).reasons();

        assertThat(reasons).contains("US$ 4,99 · ≈ $ 12.700 con impuestos", "En oferta: -50%", "95% de reseñas positivas (10.000)");
    }

    // --- modos ---

    @Test
    void modeFilterKeepsOnlyCoopOrPvp() {
        List<Candidate> all = List.of(BROTATO, VALORANT_LIKE, MANAGER);

        assertThat(names(solo(all, new RecommendationFilters(Mode.COOP, false, null)))).containsExactly("Brotato");
        assertThat(names(solo(all, new RecommendationFilters(Mode.PVP, false, null)))).containsExactly("Shooter gratis");
    }

    // --- grupo ---

    @Test
    void aGroupOnlyGetsGamesTheyCanPlayTogetherOnline() {
        Player juan = player(2, "Juan", played(VAMPIRE, 30));

        assertThat(names(RecommendationEngine.recommend(List.of(GONZA, juan), List.of(MANAGER, BROTATO), RecommendationFilters.NONE, 3)))
                .containsExactly("Brotato");
    }

    @Test
    void aGameEveryoneLikesBeatsOneThatOneLovesAndTheOtherHates() {
        Candidate horrorPlayed = game(200, "Terror jugado", COOP_ONLINE, tags("Horror", "Survival Horror"), "Horror");
        Candidate horrorNew = game(20, "Terror nuevo", COOP_ONLINE, tags("Horror", "Survival Horror"), "Horror");
        Player gonza = player(1, "Gonza", played(horrorPlayed, 200), played(VAMPIRE, 200));
        Player juan = player(2, "Juan", played(VAMPIRE, 200));

        List<ScoredGame> result = RecommendationEngine.recommend(List.of(gonza, juan), List.of(horrorNew, BROTATO),
                RecommendationFilters.NONE, 2);

        assertThat(result.get(0).game().name()).isEqualTo("Brotato");
        assertThat(result.get(1).reasons()).contains("Puede no convencer a Juan");
    }

    @Test
    void groupReasonsSayWhoPlayedTheSimilarGameAndWhoAlreadyOwnsIt() {
        Candidate game = priced(BROTATO, 499, 13_000L, 0);
        Player juan = player(2, "Juan", played(VAMPIRE, 80), playedMinutes(game, 0));
        Player pedro = player(3, "Pedro", played(CS2, 10));

        List<String> reasons = RecommendationEngine.recommend(List.of(juan, pedro), List.of(game), RecommendationFilters.NONE, 1)
                .get(0).reasons();

        assertThat(reasons).contains(
                "Parecido a Vampire Survivors, que Juan jugó 80 horas",
                "Juan ya lo tiene",
                "US$ 4,99 · ≈ $ 13.000 con impuestos cada uno de los que no lo tienen",
                "Cooperativo online");
    }

    @Test
    void groupScoresHaveOneEntryPerPlayer() {
        ScoredGame result = RecommendationEngine.recommend(
                List.of(player(1, "A"), player(2, "B"), player(3, "C")), List.of(VALORANT_LIKE), RecommendationFilters.NONE, 1).get(0);

        assertThat(result.playerScores()).containsOnlyKeys(1L, 2L, 3L);
    }

    // --- eleccion de los 3 ---

    @Test
    void theThreePicksAreDiverseWhenThereIsAnAlternative() {
        Candidate r1 = game(30, "Roguelike 1", SINGLE, tags("Roguelike", "Bullet Hell", "Pixel Graphics"), "Action");
        Candidate r2 = game(31, "Roguelike 2", SINGLE, tags("Roguelike", "Bullet Hell", "Pixel Graphics"), "Action");
        Candidate r3 = game(32, "Roguelike 3", SINGLE, tags("Roguelike", "Bullet Hell", "Pixel Graphics"), "Action");

        List<String> result = names(solo(List.of(r1, r2, r3, VALORANT_LIKE), RecommendationFilters.NONE));

        assertThat(result).hasSize(3).contains("Shooter gratis", "Roguelike 1");
    }

    @Test
    void betterReviewedGamesWinWhenTheFitIsTheSame() {
        Candidate good = reviews(game(40, "Bien valorado", SINGLE, tags("Roguelike"), "Action"), 9900, 100);
        Candidate ok = reviews(game(41, "Aceptable", SINGLE, tags("Roguelike"), "Action"), 7000, 3000);

        assertThat(solo(List.of(ok, good), RecommendationFilters.NONE).get(0).game().name()).isEqualTo("Bien valorado");
    }

    @Test
    void recommendsAtMostTheRequestedCountAndIsDeterministic() {
        List<Candidate> many = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            many.add(game(i, "Juego " + i, SINGLE, tags("Tag" + i), "Genero " + i));
        }
        List<String> first = names(solo(many, RecommendationFilters.NONE));
        java.util.Collections.reverse(many);

        assertThat(first).hasSize(3).isEqualTo(names(solo(many, RecommendationFilters.NONE)));
    }

    @Test
    void emptyInputsAndMissingPlayers() {
        assertThat(solo(List.of(), RecommendationFilters.NONE)).isEmpty();
        assertThatThrownBy(() -> RecommendationEngine.recommend(List.of(), List.of(), RecommendationFilters.NONE, 3))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aBrandNewUserStillGetsWellReviewedGames() {
        List<ScoredGame> result = RecommendationEngine.recommend(List.of(player(9, "Nuevo")), List.of(BROTATO, MANAGER),
                RecommendationFilters.NONE, 3);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).score()).isBetween(0.0, 1.0);
    }

    @Test
    void qualityPenalisesSmallSamples() {
        Candidate tiny = reviews(BROTATO, 9, 1);
        Candidate big = reviews(BROTATO, 900, 100);

        assertThat(big.quality()).isGreaterThan(tiny.quality());
        assertThat(reviews(BROTATO, 0, 0).quality()).isZero();
    }

    @Test
    void formatting() {
        assertThat(Reasons.hours(39271)).isEqualTo("655 horas");
        assertThat(Reasons.hours(60)).isEqualTo("1 hora");
        assertThat(Reasons.usd(499)).isEqualTo("US$ 4,99");
        assertThat(Reasons.usd(6999)).isEqualTo("US$ 69,99");
        assertThat(Reasons.ars(1_234_567)).isEqualTo("$ 1.234.567");
    }

    @Test
    void multiplayerShooterWithoutCoopSaysPvpOrMultiplayer() {
        assertThat(solo(List.of(VALORANT_LIKE), RecommendationFilters.NONE).get(0).reasons()).contains("PvP online", "Gratis");
        Candidate plain = free(50, "Multi", MULTI, tags("FPS"), "Action");
        assertThat(solo(List.of(plain), RecommendationFilters.NONE).get(0).reasons()).contains("Multijugador");
    }
}
