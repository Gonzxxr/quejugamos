package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.EmbeddingScoringTest.FARM;
import static com.gonza.quejugamos.recommendation.EmbeddingScoringTest.PUZZLE;
import static com.gonza.quejugamos.recommendation.EmbeddingScoringTest.SHOOTER;
import static com.gonza.quejugamos.recommendation.EmbeddingScoringTest.g;
import static com.gonza.quejugamos.recommendation.EmbeddingScoringTest.unit;
import static com.gonza.quejugamos.recommendation.EmbeddingScoringTest.vectors;
import static com.gonza.quejugamos.recommendation.Fixtures.played;
import static com.gonza.quejugamos.recommendation.Fixtures.playedRecently;
import static com.gonza.quejugamos.recommendation.Fixtures.player;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class TasteCacheTest {

    static final Candidate CS = g(1, "Shooter", "FPS");
    static final Candidate STARDEW = g(2, "Granja", "Farming");
    static final Candidate TETRIS = g(3, "Puzzle", "Puzzle");
    static final GameEmbeddings EMB = vectors(1, SHOOTER, 2, FARM, 3, PUZZLE, 10, unit(1, 0.2, 0));

    final TasteCache cache = new TasteCache();

    @Test
    void theSameLibraryReusesTheTasteAndWhatItAlreadyMeasured() {
        EmbeddingTaste first = cache.get(player(1, "Gonza", played(CS, 300), played(STARDEW, 10)), EMB);
        first.affinity(10, EMB.get(10));

        // El jugador se vuelve a leer de la base en cada pedido: es otro objeto, con los mismos juegos y horas.
        EmbeddingTaste again = cache.get(player(1, "Gonza", played(STARDEW, 10), played(CS, 300)), EMB);

        assertThat(again).isSameAs(first);
        assertThat(again.memoizedCount()).isEqualTo(1);
    }

    @Test
    void afterASyncWithMoreHoursOrAnotherGameTheTasteIsBuiltAgain() {
        EmbeddingTaste first = cache.get(player(1, "Gonza", played(CS, 300)), EMB);

        EmbeddingTaste moreHours = cache.get(player(1, "Gonza", played(CS, 301)), EMB);
        EmbeddingTaste newGame = cache.get(player(1, "Gonza", played(CS, 301), played(TETRIS, 5)), EMB);
        EmbeddingTaste recent = cache.get(player(1, "Gonza", playedRecently(CS, 301), played(TETRIS, 5)), EMB);

        assertThat(moreHours).isNotSameAs(first);
        assertThat(newGame).isNotSameAs(moreHours);
        assertThat(recent).isNotSameAs(newGame);
    }

    @Test
    void otherVectorsBuildTheTasteAgainEvenWithTheSameLibrary() {
        EmbeddingTaste first = cache.get(player(1, "Gonza", played(CS, 300)), EMB);

        GameEmbeddings reloaded = vectors(1, SHOOTER, 2, FARM, 3, PUZZLE, 10, unit(0, 1, 0));
        EmbeddingTaste other = cache.get(player(1, "Gonza", played(CS, 300)), reloaded);

        assertThat(other).isNotSameAs(first);
    }

    @Test
    void eachPersonHasTheirOwn() {
        EmbeddingTaste gonza = cache.get(player(1, "Gonza", played(CS, 300)), EMB);
        EmbeddingTaste juan = cache.get(player(2, "Juan", played(CS, 300)), EMB);

        assertThat(juan).isNotSameAs(gonza);
        assertThat(cache.get(player(1, "Gonza", played(CS, 300)), EMB)).isSameAs(gonza);
    }

    @Test
    void onlyKeepsTheMostRecentPeople() {
        for (long id = 1; id <= TasteCache.MAX_USERS + 20; id++) {
            cache.get(player(id, "P" + id, played(CS, 300)), EMB);
        }
        assertThat(cache.size()).isEqualTo(TasteCache.MAX_USERS);
    }

    @Test
    void theMeasuredAffinityIsExactlyTheOneComputedFresh() {
        EmbeddingTaste taste = EmbeddingTaste.of(player(1, "Gonza", played(CS, 300), played(STARDEW, 40)), EMB);
        for (long id : new long[] {1, 2, 3, 10}) {
            double fresh = taste.affinity(EMB.get(id));
            assertThat(taste.affinity(id, EMB.get(id))).isEqualTo(fresh);
            assertThat(taste.affinity(id, EMB.get(id))).isEqualTo(fresh);
        }
        assertThat(taste.affinity(99, null)).isZero();
        assertThat(taste.memoizedCount()).isEqualTo(4);
    }

    @Test
    void recommendingWithTheCacheGivesTheSameAsWithoutItEveryTime() {
        Random random = new Random(39);
        Map<Long, float[]> vectors = new HashMap<>();
        List<Candidate> catalog = new ArrayList<>();
        String[] tags = {"FPS", "Farming", "Puzzle", "Roguelike", "Horror", "RPG"};
        for (long id = 1; id <= 300; id++) {
            catalog.add(g(id, "Juego " + id, tags[random.nextInt(tags.length)], tags[random.nextInt(tags.length)]));
            vectors.put(id, unit(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()));
        }
        GameEmbeddings emb = new GameEmbeddings(vectors);
        Player gonza = player(1, "Gonza", played(catalog.get(0), 300), played(catalog.get(1), 20), played(catalog.get(2), 3));
        Player juan = player(2, "Juan", played(catalog.get(3), 100), playedRecently(catalog.get(4), 8));
        List<Candidate> candidates = catalog.subList(5, catalog.size());

        for (List<Player> players : List.of(List.of(gonza), List.of(juan), List.of(gonza, juan))) {
            List<ScoredGame> expected = RecommendationEngine.recommend(players, candidates, RecommendationFilters.NONE, 15,
                    SocialProof.NONE, emb);
            for (int round = 0; round < 3; round++) {
                assertThat(RecommendationEngine.recommend(players, candidates, RecommendationFilters.NONE, 15,
                        SocialProof.NONE, emb, cache::get)).as("ronda %d", round).isEqualTo(expected);
            }
        }
    }
}
