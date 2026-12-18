package com.gonza.quejugamos.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class PickDiverseTest {

    private static final String[] TAGS = {"Roguelike", "Farming", "Shooter", "Horror", "Puzzle", "RPG", "Survival",
        "Racing", "Strategy", "Platformer", "Sandbox", "Card Game"};
    private static final String[] GENRES = {"Action", "Indie", "RPG", "Simulation", "Strategy", "Adventure"};

    /** Como era antes del 18 dic 2026: el parecido contra todos los elegidos, recalculado en cada vuelta. */
    private static List<ScoredGame> oldPickDiverse(List<ScoredGame> pool, int count) {
        List<ScoredGame> remaining = new ArrayList<>(pool);
        List<ScoredGame> picked = new ArrayList<>();
        while (picked.size() < count && !remaining.isEmpty()) {
            ScoredGame best = null;
            double bestValue = Double.NEGATIVE_INFINITY;
            for (ScoredGame candidate : remaining) {
                double overlap = picked.stream()
                        .mapToDouble(p -> RecommendationEngine.overlap(p.game(), candidate.game())).max().orElse(0);
                double value = candidate.score() - RecommendationEngine.DIVERSITY_PENALTY * overlap;
                if (value > bestValue) {
                    bestValue = value;
                    best = candidate;
                }
            }
            picked.add(best);
            remaining.remove(best);
        }
        return picked;
    }

    private static List<ScoredGame> randomPool(Random random, int size) {
        List<ScoredGame> pool = new ArrayList<>();
        for (int id = 1; id <= size; id++) {
            Map<String, Integer> votes = new LinkedHashMap<>();
            // Algunos sin tags, para que se mida por generos.
            int tagCount = random.nextInt(6) == 0 ? 0 : 1 + random.nextInt(5);
            for (int t = 0; t < tagCount; t++) {
                votes.putIfAbsent(TAGS[random.nextInt(TAGS.length)], 1 + random.nextInt(1000));
            }
            String[] genres = random.ints(1 + random.nextInt(3), 0, GENRES.length).distinct().mapToObj(g -> GENRES[g])
                    .toArray(String[]::new);
            Candidate c = Fixtures.game(id, "Juego " + id, Fixtures.SINGLE, TagVector.fromVotes(votes), genres);
            // Puntajes redondeados a 2 decimales: muchos empates, que es donde un cambio de orden se notaria.
            double score = Math.round(random.nextDouble() * 100) / 100.0;
            pool.add(new ScoredGame(c, score, Map.of(), List.of(), Map.of()));
        }
        // El motor los ordena de mejor a peor antes de elegir.
        pool.sort((a, b) -> Double.compare(b.score(), a.score()));
        return pool;
    }

    @Test
    void choosesExactlyTheSameGamesInTheSameOrderAsBefore() {
        Random random = new Random(18);
        for (int round = 0; round < 40; round++) {
            List<ScoredGame> pool = randomPool(random, 20 + random.nextInt(400));
            for (int count : new int[] {3, 15, 48}) {
                assertThat(RecommendationEngine.pickDiverse(pool, count))
                        .as("vuelta %d, %d juegos", round, count)
                        .containsExactlyElementsOf(oldPickDiverse(pool, count));
            }
        }
    }

    @Test
    void fewerCandidatesThanAskedReturnsThemAll() {
        List<ScoredGame> pool = randomPool(new Random(1), 5);

        assertThat(RecommendationEngine.pickDiverse(pool, 48)).hasSize(5).containsExactlyInAnyOrderElementsOf(pool);
        assertThat(RecommendationEngine.pickDiverse(List.of(), 3)).isEmpty();
    }
}
