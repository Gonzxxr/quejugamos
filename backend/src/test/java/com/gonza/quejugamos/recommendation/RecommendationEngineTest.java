package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.Fixtures.COOP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.MULTI;
import static com.gonza.quejugamos.recommendation.Fixtures.PVP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.SINGLE;
import static com.gonza.quejugamos.recommendation.Fixtures.freeGame;
import static com.gonza.quejugamos.recommendation.Fixtures.game;
import static com.gonza.quejugamos.recommendation.Fixtures.owned;
import static com.gonza.quejugamos.recommendation.Fixtures.ownedRecently;
import static com.gonza.quejugamos.recommendation.Fixtures.player;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gonza.quejugamos.catalog.GameModes;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecommendationEngineTest {

    private static List<String> names(List<ScoredGame> games) {
        return games.stream().map(g -> g.game().name()).toList();
    }

    // --- solo ---

    @Test
    void recommendsAtMostTheRequestedCount() {
        List<Candidate> many = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            many.add(game(i, "Juego " + i, SINGLE, "Genero " + i));
        }

        assertThat(RecommendationEngine.recommend(List.of(player(1, "Gonza")), many, 3)).hasSize(3);
    }

    @Test
    void returnsWhatThereIsWhenThereAreFewerCandidates() {
        assertThat(RecommendationEngine.recommend(List.of(player(1, "Gonza")),
                List.of(game(1, "Unico", SINGLE, "RPG")), 3)).hasSize(1);
        assertThat(RecommendationEngine.recommend(List.of(player(1, "Gonza")), List.of(), 3)).isEmpty();
    }

    @Test
    void needsAtLeastOnePlayer() {
        assertThatThrownBy(() -> RecommendationEngine.recommend(List.of(), List.of(), 3))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aFreeGameInMyFavouriteGenreBeatsOneInAGenreINeverPlay() {
        Candidate myRpg = game(1, "Mi RPG", SINGLE, "RPG");
        Candidate otherRpg = freeGame(2, "RPG gratis", SINGLE, "RPG");
        Candidate racing = freeGame(3, "Carreras gratis", SINGLE, "Racing");
        Player gonza = player(1, "Gonza", owned(myRpg, 50));

        List<ScoredGame> result = RecommendationEngine.recommend(List.of(gonza), List.of(racing, otherRpg), 2);

        assertThat(names(result)).containsExactly("RPG gratis", "Carreras gratis");
        assertThat(result.get(0).score()).isGreaterThan(result.get(1).score());
    }

    @Test
    void aGameIAlreadyLoveScoresHigherThanAnUnplayedOneOfTheSameGenre() {
        Candidate loved = game(1, "Favorito", SINGLE, "RPG");
        Candidate untouched = game(2, "Sin jugar", SINGLE, "RPG");
        Player gonza = player(1, "Gonza", owned(loved, 200), owned(untouched, 0));

        List<ScoredGame> result = RecommendationEngine.recommend(List.of(gonza), List.of(untouched, loved), 2);

        assertThat(result.get(0).game().name()).isEqualTo("Favorito");
    }

    @Test
    void recentPlayGivesABonus() {
        Candidate a = game(1, "Viejo", SINGLE, "RPG");
        Candidate b = game(2, "Actual", SINGLE, "RPG");
        Player gonza = player(1, "Gonza", owned(a, 30), ownedRecently(b, 30));

        assertThat(RecommendationEngine.recommend(List.of(gonza), List.of(a, b), 1).get(0).game().name()).isEqualTo("Actual");
    }

    @Test
    void scoresStayBetweenZeroAndOne() {
        Candidate a = game(1, "a", SINGLE, "RPG");
        Player gonza = player(1, "Gonza", ownedRecently(a, 5000));

        ScoredGame result = RecommendationEngine.recommend(List.of(gonza), List.of(a), 1).get(0);

        assertThat(result.score()).isBetween(0.0, 1.0);
    }

    @Test
    void theThreePicksAreDiverseWhenThereIsAnAlternative() {
        // Tres shooters casi iguales y una estrategia un poco peor: la estrategia entra en el top 3.
        Candidate s1 = game(1, "Shooter 1", SINGLE, "Action", "Shooter");
        Candidate s2 = game(2, "Shooter 2", SINGLE, "Action", "Shooter");
        Candidate s3 = game(3, "Shooter 3", SINGLE, "Action", "Shooter");
        Candidate strategy = game(4, "Estrategia", SINGLE, "Strategy");
        Player gonza = player(1, "Gonza",
                owned(s1, 40), owned(s2, 40), owned(s3, 40), owned(strategy, 20));

        List<ScoredGame> result = RecommendationEngine.recommend(List.of(gonza), List.of(s1, s2, s3, strategy), 3);

        // El primero es el mejor; la estrategia entra segunda aunque puntua menos que los otros shooters.
        assertThat(names(result)).containsExactly("Shooter 1", "Estrategia", "Shooter 2");
    }

    @Test
    void whenEverythingIsTheSameGenreItStillReturnsThree() {
        List<Candidate> all = List.of(
                game(1, "a", SINGLE, "Action"), game(2, "b", SINGLE, "Action"), game(3, "c", SINGLE, "Action"));

        assertThat(RecommendationEngine.recommend(List.of(player(1, "Gonza")), all, 3)).hasSize(3);
    }

    @Test
    void theResultIsDeterministic() {
        List<Candidate> all = List.of(
                game(3, "c", SINGLE, "Action"), game(1, "a", SINGLE, "Action"), game(2, "b", SINGLE, "RPG"));

        List<String> first = names(RecommendationEngine.recommend(List.of(player(1, "Gonza")), all, 3));
        List<String> second = names(RecommendationEngine.recommend(List.of(player(1, "Gonza")), List.of(all.get(2), all.get(0), all.get(1)), 3));

        assertThat(first).isEqualTo(second);
    }

    @Test
    void withNoHistoryTheBetterReviewedGameWinsTheTie() {
        Candidate meh = new Candidate(1, "Meh", true, null, 55, java.util.Set.of("RPG"), SINGLE);
        Candidate great = new Candidate(2, "Gran juego", true, null, 92, java.util.Set.of("RPG"), SINGLE);

        assertThat(RecommendationEngine.recommend(List.of(player(1, "Nuevo")), List.of(meh, great), 1).get(0).game().name())
                .isEqualTo("Gran juego");
    }

    @Test
    void soloReasonsSpeakToTheUser() {
        Candidate rpg = game(1, "RPG", SINGLE, "RPG");
        Player gonza = player(1, "Gonza", ownedRecently(rpg, 655));

        List<String> reasons = RecommendationEngine.recommend(List.of(gonza), List.of(rpg), 1).get(0).reasons();

        assertThat(reasons).containsExactly(
                "Ya está en tu biblioteca",
                "Le dedicaste 655 horas",
                "Lo jugaste en las últimas dos semanas",
                "Coincide con lo que más jugás: RPG");
    }

    @Test
    void aFreeUnownedGameSaysSo() {
        assertThat(RecommendationEngine.recommend(List.of(player(1, "Gonza")),
                List.of(freeGame(1, "Gratis", SINGLE, "Action")), 1).get(0).reasons())
                .contains("Gratis, todavía no lo tenés");
    }

    @Test
    void hoursAreFormattedWithThousandsSeparator() {
        assertThat(Reasons.hours(39271)).isEqualTo("655 horas");
        assertThat(Reasons.hours(120_000)).isEqualTo("2.000 horas");
        assertThat(Reasons.hours(60)).isEqualTo("1 hora");
    }

    // --- grupo ---

    @Test
    void aGroupOnlyGetsGamesTheyCanPlayTogetherOnline() {
        Candidate single = game(1, "Solo un jugador", SINGLE, "RPG");
        Candidate coop = game(2, "Coop", COOP_ONLINE, "RPG");
        Player a = player(1, "Gonza", owned(single, 100), owned(coop, 10));
        Player b = player(2, "Juan", owned(single, 100), owned(coop, 10));

        assertThat(names(RecommendationEngine.recommend(List.of(a, b), List.of(single, coop), 3))).containsExactly("Coop");
    }

    @Test
    void aGameEveryoneLikesBeatsOneThatOneLovesAndTheOtherHates() {
        // Mismo promedio, distinto minimo: el minimo decide.
        Candidate divisive = game(1, "Divisivo", COOP_ONLINE, "Horror");
        Candidate consensus = game(2, "Consenso", COOP_ONLINE, "Action");
        Candidate horrorFav = game(10, "Terror favorito", SINGLE, "Horror");
        Candidate actionFav = game(11, "Accion favorita", SINGLE, "Action");
        Player gonza = player(1, "Gonza", owned(horrorFav, 100), owned(actionFav, 100));
        Player juan = player(2, "Juan", owned(actionFav, 100));

        List<ScoredGame> result = RecommendationEngine.recommend(List.of(gonza, juan), List.of(divisive, consensus), 2);

        assertThat(result.get(0).game().name()).isEqualTo("Consenso");
        assertThat(result.get(1).playerScores().get(2L)).isZero();
    }

    @Test
    void groupReasonsNameWhoPlayedItAndWarnAboutWhoMightNotLikeIt() {
        Candidate horror = game(1, "Terror", COOP_ONLINE, "Horror");
        Player gonza = player(1, "Gonza", ownedRecently(horror, 80));
        Player juan = player(2, "Juan", owned(horror, 0));

        List<String> reasons = RecommendationEngine.recommend(List.of(gonza, juan), List.of(horror), 1).get(0).reasons();

        assertThat(reasons).contains(
                "Lo tienen todos",
                "Cooperativo online",
                "Gonza le dedicó 80 horas",
                "Gonza lo jugó en las últimas dos semanas",
                "Puede no convencer a Juan");
    }

    @Test
    void aFreeGameTellsWhoStillNeedsToDownloadIt() {
        Candidate free = freeGame(1, "Gratis", PVP_ONLINE, "Action");
        Player gonza = player(1, "Gonza", owned(free, 10));

        List<String> reasons = RecommendationEngine.recommend(
                List.of(gonza, player(2, "Juan"), player(3, "Pedro")), List.of(free), 1).get(0).reasons();

        assertThat(reasons).contains("Gratis: Juan y Pedro lo pueden bajar", "PvP online");
    }

    @Test
    void plainMultiplayerSaysMultiplayerAndCoopWithPvpSaysBoth() {
        GameModes both = new GameModes(false, true, true, true, false, true, true, false);
        Player a = player(1, "A");
        Player b = player(2, "B");

        assertThat(RecommendationEngine.recommend(List.of(a, b), List.of(freeGame(1, "CS", MULTI, "Action")), 1)
                .get(0).reasons()).contains("Multijugador");
        assertThat(RecommendationEngine.recommend(List.of(a, b), List.of(freeGame(1, "Mix", both, "Action")), 1)
                .get(0).reasons()).contains("Cooperativo online", "También tiene PvP online");
    }

    @Test
    void groupScoresHaveOneEntryPerPlayer() {
        Candidate g = freeGame(1, "g", COOP_ONLINE, "Action");

        ScoredGame result = RecommendationEngine.recommend(
                List.of(player(1, "A"), player(2, "B"), player(3, "C")), List.of(g), 1).get(0);

        assertThat(result.playerScores()).containsOnlyKeys(1L, 2L, 3L);
    }

    @Test
    void jaccardOfGenreSets() {
        assertThat(RecommendationEngine.jaccard(java.util.Set.of("a", "b"), java.util.Set.of("b", "c"))).isEqualTo(1.0 / 3);
        assertThat(RecommendationEngine.jaccard(java.util.Set.of(), java.util.Set.of())).isZero();
        assertThat(RecommendationEngine.jaccard(java.util.Set.of("a"), java.util.Set.of("a"))).isEqualTo(1.0);
    }
}
