package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.EmbeddingScoringTest.g;
import static com.gonza.quejugamos.recommendation.EmbeddingScoringTest.unit;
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

/** Armar los motivos solo para los elegidos (D-39) tiene que dar exactamente lo mismo que armarlos para todos. */
class LazyReasonsTest {

    /** Como era antes del 18 dic 2026: cada candidato con sus motivos, y despues ordenar y elegir. */
    private static List<ScoredGame> oldRecommend(List<Player> players, List<Candidate> candidates, int count,
            GameEmbeddings emb) {
        RecommendationEngine.Scoring scoring = RecommendationEngine.Scoring.of(players, emb);
        List<ScoredGame> pool = new ArrayList<>();
        for (Candidate c : candidates) {
            if (RecommendationEngine.eligible(players, c, RecommendationFilters.NONE, players.size() > 1)) {
                pool.add(RecommendationEngine.score(players, c, SocialProof.NONE, scoring));
            }
        }
        pool.sort(RecommendationEngine.BEST_FIRST);
        return RecommendationEngine.pickDiverse(pool, count);
    }

    @Test
    void theChosenGamesAndTheirReasonsAreTheSameAsBefore() {
        Random random = new Random(39);
        String[] tags = {"FPS", "Farming", "Puzzle", "Roguelike", "Horror", "RPG", "Survival", "Racing"};
        Map<Long, float[]> vectors = new HashMap<>();
        List<Candidate> catalog = new ArrayList<>();
        for (long id = 1; id <= 400; id++) {
            catalog.add(g(id, "Juego " + id, tags[random.nextInt(tags.length)], tags[random.nextInt(tags.length)]));
            vectors.put(id, unit(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()));
        }
        List<OwnedGameStats> gonzaGames = new ArrayList<>();
        List<OwnedGameStats> juanGames = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            gonzaGames.add(played(catalog.get(i), 1 + random.nextInt(300)));
            juanGames.add(playedRecently(catalog.get(40 + i), 1 + random.nextInt(50)));
        }
        Player gonza = player(1, "Gonza", gonzaGames.toArray(OwnedGameStats[]::new));
        Player juan = player(2, "Juan", juanGames.toArray(OwnedGameStats[]::new));
        List<Candidate> candidates = catalog.subList(80, catalog.size());

        boolean sawSimilarGame = false;
        for (GameEmbeddings emb : List.of(GameEmbeddings.NONE, new GameEmbeddings(vectors))) {
            for (List<Player> players : List.of(List.of(gonza), List.of(juan), List.of(gonza, juan))) {
                for (int count : new int[] {3, 15, 48}) {
                    List<ScoredGame> expected = oldRecommend(players, candidates, count, emb);
                    List<ScoredGame> actual = RecommendationEngine.recommend(players, candidates, RecommendationFilters.NONE,
                            count, SocialProof.NONE, emb);
                    assertThat(actual).as("%s, %d juegos", players, count).isEqualTo(expected);
                    sawSimilarGame |= actual.stream().anyMatch(s -> s.reasons().stream().anyMatch(r -> r.startsWith("Parecido a")));
                }
            }
        }
        assertThat(sawSimilarGame).as("que los motivos se hayan armado de verdad").isTrue();
    }
}
