package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.EmbeddingScoringTest.FARM;
import static com.gonza.quejugamos.recommendation.EmbeddingScoringTest.PUZZLE;
import static com.gonza.quejugamos.recommendation.EmbeddingScoringTest.SHOOTER;
import static com.gonza.quejugamos.recommendation.EmbeddingScoringTest.g;
import static com.gonza.quejugamos.recommendation.EmbeddingScoringTest.unit;
import static com.gonza.quejugamos.recommendation.EmbeddingScoringTest.vectors;
import static com.gonza.quejugamos.recommendation.Fixtures.played;
import static com.gonza.quejugamos.recommendation.Fixtures.playedMinutes;
import static com.gonza.quejugamos.recommendation.Fixtures.player;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** El gusto de quien eligio juegos en vez de tener horas en Steam (D-50). */
class FavoritesTasteTest {

    static final Candidate STARDEW = g(2, "Stardew Valley", "Farming");
    static final Candidate CS = g(1, "Counter-Strike 2", "FPS");
    static final Candidate TETRIS = g(3, "Tetris", "Puzzle");
    static final Candidate FARM_GAME = g(10, "Otra granja", "Farming");
    static final Candidate SHOOTER_GAME = g(11, "Otro shooter", "FPS");
    static final GameEmbeddings EMB = vectors(1, SHOOTER, 2, FARM, 3, PUZZLE, 10, unit(0, 1, 0.1), 11, unit(1, 0, 0.1));

    static Player choosing(long id, String name, List<OwnedGameStats> library, Candidate... favorites) {
        Map<Long, OwnedGameStats> lib = new HashMap<>();
        library.forEach(o -> lib.put(o.gameId(), o));
        Map<Long, OwnedGameStats> favs = new HashMap<>();
        for (Candidate c : favorites) {
            favs.put(c.gameId(), playedMinutes(c, Player.FAVORITE_MINUTES));
        }
        return Player.of(id, name, lib, favs);
    }

    static List<ScoredGame> recommend(GameEmbeddings emb, Player... players) {
        return RecommendationEngine.recommend(List.of(players), List.of(STARDEW, FARM_GAME, SHOOTER_GAME),
                RecommendationFilters.NONE, 3, SocialProof.NONE, emb);
    }

    @Test
    void whatIChoseDecidesTheOrderWithAndWithoutEmbeddings() {
        for (GameEmbeddings emb : List.of(EMB, GameEmbeddings.NONE)) {
            assertThat(recommend(emb, choosing(1, "Gonza", List.of(), STARDEW)).get(0).game().name()).isEqualTo("Otra granja");
            assertThat(recommend(emb, choosing(1, "Gonza", List.of(), CS)).get(0).game().name()).isEqualTo("Otro shooter");
        }
    }

    @Test
    void aFavoriteIsNotRecommendedNorCountsAsOwned() {
        Player gonza = choosing(1, "Gonza", List.of(), STARDEW);

        assertThat(gonza.owns(STARDEW.gameId())).isFalse();
        assertThat(recommend(EMB, gonza)).extracting(s -> s.game().name()).doesNotContain("Stardew Valley");
        // Tampoco en grupo: alguien ya lo conoce.
        assertThat(recommend(EMB, gonza, player(2, "Juan", played(CS, 50))))
                .extracting(s -> s.game().name()).doesNotContain("Stardew Valley");
        assertThat(RecommendationEngine.eligible(List.of(gonza, player(2, "Juan", played(STARDEW, 1))), STARDEW,
                new RecommendationFilters(RecommendationFilters.Mode.ANY, false, null, false, java.util.Set.of(),
                        RecommendationFilters.Ownership.ALL_OWN), true)).as("lo tenemos todos").isFalse();
    }

    @Test
    void theReasonsNameTheGameAndNeverInventHours() {
        for (GameEmbeddings emb : List.of(EMB, GameEmbeddings.NONE)) {
            List<String> solo = recommend(emb, choosing(1, "Gonza", List.of(), STARDEW)).get(0).reasons();
            assertThat(solo).contains("Porque te gusta Stardew Valley", "Tiene lo que te gusta: Farming");
            assertThat(solo.toString()).doesNotContain("hora").doesNotContain("jugás");
        }

        List<String> group = recommend(EMB, choosing(1, "Gonza", List.of(), STARDEW), choosing(2, "Juan", List.of(), STARDEW))
                .get(0).reasons();
        assertThat(group).anyMatch(r -> r.startsWith("Parecido a Stardew Valley, que le gusta a "));
        assertThat(group.toString()).doesNotContain("hora");
    }

    @Test
    void withThreeGamesReallyPlayedOnlySteamCounts() {
        OwnedGameStats a = played(CS, 50);
        OwnedGameStats b = played(SHOOTER_GAME, 10);
        Player two = choosing(1, "Gonza", List.of(a, b, playedMinutes(TETRIS, 120)), STARDEW);
        Player three = choosing(1, "Gonza", List.of(a, b, playedMinutes(TETRIS, 121)), STARDEW);

        assertThat(two.usesFavorites()).isTrue();
        assertThat(two.taste().tagWeight("Farming")).isPositive();
        assertThat(three.usesFavorites()).isFalse();
        assertThat(three.taste()).isEqualTo(player(1, "Gonza", a, b, playedMinutes(TETRIS, 121)).taste());
    }

    @Test
    void ifIAlsoPlayedItALotTheRealHoursAreShown() {
        Player gonza = choosing(1, "Gonza", List.of(played(STARDEW, 80)), STARDEW);

        assertThat(gonza.likesByChoice(STARDEW.gameId())).isFalse();
        assertThat(recommend(EMB, gonza).get(0).reasons()).contains("Parecido a Stardew Valley (80 horas)");
    }

    @Test
    void changingTheFavoritesDiscardsTheCachedTaste() {
        TasteCache cache = new TasteCache();
        EmbeddingTaste farm = cache.get(choosing(1, "Gonza", List.of(), STARDEW), EMB);

        assertThat(cache.get(choosing(1, "Gonza", List.of(), STARDEW), EMB)).isSameAs(farm);
        assertThat(cache.get(choosing(1, "Gonza", List.of(), CS), EMB)).isNotSameAs(farm);
    }
}
