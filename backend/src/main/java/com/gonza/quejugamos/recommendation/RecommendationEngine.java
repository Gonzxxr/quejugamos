package com.gonza.quejugamos.recommendation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Motor de recomendacion nivel 1. Es codigo puro (no toca la base ni la red) para poder probarlo con casos
 * armados a mano.
 *
 * <p>Puntaje de un jugador para un juego (0 a 1):
 * <ul>
 *   <li>60% afinidad: promedio de cuanto le gustan los generos del juego ({@link TasteProfile});</li>
 *   <li>40% historial: si ya lo jugo, {@code log(1 + horas) / log(1 + 100)}, tope 1 (100 h = le encanta);</li>
 *   <li>+0,1 si lo jugo en las ultimas dos semanas.</li>
 * </ul>
 * Puntaje del grupo: {@code 0,5 x promedio + 0,5 x minimo}. El minimo hace que un juego que a uno no le gusta
 * nada baje aunque al resto le encante.
 *
 * <p>Diversidad: se eligen de a uno, restando al puntaje {@value #DIVERSITY_PENALTY} por la superposicion de
 * generos (Jaccard) con lo ya elegido. Steam no indica cual es el genero principal, asi que "generos
 * distintos" se aproxima de esta forma en vez de exigirse.
 */
public final class RecommendationEngine {

    static final double AFFINITY_WEIGHT = 0.6;
    static final double HISTORY_WEIGHT = 0.4;
    static final double RECENT_BONUS = 0.1;
    static final double HISTORY_SATURATION_HOURS = 100;
    static final double DIVERSITY_PENALTY = 0.6;
    /** Debajo de esto se avisa que el juego puede no convencer a ese integrante. */
    static final double LOW_PLAYER_SCORE = 0.25;
    /** Un genero cuenta como "lo que mas juega" desde este peso. */
    static final double FAVOURITE_GENRE_WEIGHT = 0.5;

    private RecommendationEngine() {
    }

    /**
     * @param players    el usuario solo, o los integrantes del grupo
     * @param candidates juegos posibles (ya filtrados por propiedad y precio)
     * @param count      cuantos recomendar como maximo
     */
    public static List<ScoredGame> recommend(List<Player> players, List<Candidate> candidates, int count) {
        if (players.isEmpty()) {
            throw new IllegalArgumentException("Hace falta al menos un jugador");
        }
        boolean group = players.size() > 1;
        List<ScoredGame> pool = new ArrayList<>();
        for (Candidate c : candidates) {
            if (CandidateFilter.isPlayable(c, group)) {
                pool.add(score(players, c));
            }
        }
        pool.sort(BEST_FIRST);
        return pickDiverse(pool, count);
    }

    private static final Comparator<ScoredGame> BEST_FIRST = Comparator
            .comparingDouble(ScoredGame::score).reversed()
            .thenComparing(s -> s.game().metacriticScore() == null ? 0 : -s.game().metacriticScore())
            .thenComparingLong(s -> s.game().gameId());

    static ScoredGame score(List<Player> players, Candidate c) {
        Map<Long, Double> perPlayer = new LinkedHashMap<>();
        for (Player p : players) {
            perPlayer.put(p.userId(), playerScore(p, c));
        }
        double mean = perPlayer.values().stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double min = perPlayer.values().stream().mapToDouble(Double::doubleValue).min().orElse(0);
        double groupScore = players.size() == 1 ? mean : 0.5 * mean + 0.5 * min;
        return new ScoredGame(c, groupScore, perPlayer, Reasons.build(players, c, perPlayer));
    }

    static double playerScore(Player p, Candidate c) {
        double affinity = c.genres().stream().mapToDouble(p.taste()::weight).average().orElse(0);
        OwnedGameStats own = p.library().get(c.gameId());
        double history = own == null || own.minutes() <= 0
                ? 0
                : Math.min(1, Math.log1p(own.hours()) / Math.log1p(HISTORY_SATURATION_HOURS));
        double recent = own != null && own.minutesLastTwoWeeks() > 0 ? RECENT_BONUS : 0;
        return Math.min(1, AFFINITY_WEIGHT * affinity + HISTORY_WEIGHT * history + recent);
    }

    private static List<ScoredGame> pickDiverse(List<ScoredGame> pool, int count) {
        List<ScoredGame> remaining = new ArrayList<>(pool);
        List<ScoredGame> picked = new ArrayList<>();
        while (picked.size() < count && !remaining.isEmpty()) {
            ScoredGame best = null;
            double bestValue = Double.NEGATIVE_INFINITY;
            for (ScoredGame candidate : remaining) {
                double overlap = picked.stream()
                        .mapToDouble(p -> jaccard(p.game().genres(), candidate.game().genres()))
                        .max().orElse(0);
                double value = candidate.score() - DIVERSITY_PENALTY * overlap;
                // Ante empate gana el que ya venia primero (remaining esta ordenada), asi el resultado es estable.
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

    static double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() && b.isEmpty()) {
            return 0;
        }
        Set<String> intersection = new HashSet<>(a);
        intersection.retainAll(b);
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        return (double) intersection.size() / union.size();
    }
}
