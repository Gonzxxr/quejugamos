package com.gonza.quejugamos.recommendation;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Evidencia social para el empuje colaborativo (D-20): por juego, las personas que lo eligieron (o abrieron) desde la
 * app y lo jugaron mas de 2 horas en los 14 dias siguientes, con su perfil de gustos. Solo exitos reales: clics o
 * aperturas sin juego no cuentan.
 *
 * @param byGame id de juego -> quienes tuvieron exito con el
 */
public record SocialProof(Map<Long, List<Success>> byGame, Settings settings) {

    public record Success(long userId, TasteProfile taste) {
    }

    /**
     * @param minPeople     cuantas personas distintas parecidas hacen falta para empujar (evita que el gusto de una
     *                      sola persona contamine a todos)
     * @param minSimilarity desde cuanto (0 a 1) dos perfiles cuentan como "gustos parecidos"
     * @param maxBoost      lo maximo que puede sumar al puntaje (que va de 0 a 1)
     */
    public record Settings(int minPeople, double minSimilarity, double maxBoost) {
        public static final Settings DEFAULT = new Settings(3, 0.5, 0.1);
    }

    public static final SocialProof NONE = new SocialProof(Map.of(), Settings.DEFAULT);

    public SocialProof {
        byGame = Map.copyOf(byGame);
    }

    /** Cuantas personas parecidas a este jugador lo amaron, y que tan parecidas en promedio. */
    public record Evidence(Set<Long> people, double meanSimilarity) {
        static final Evidence NONE = new Evidence(Set.of(), 0);
    }

    /** @param exclude los propios integrantes: no son evidencia de si mismos */
    Evidence evidence(Player player, long gameId, Set<Long> exclude) {
        List<Success> successes = byGame.get(gameId);
        if (successes == null || player.taste().isEmpty()) {
            return Evidence.NONE;
        }
        Set<Long> people = new HashSet<>();
        double sum = 0;
        for (Success s : successes) {
            if (exclude.contains(s.userId()) || people.contains(s.userId())) {
                continue;
            }
            double sim = similarity(player.taste(), s.taste());
            if (sim >= settings.minSimilarity()) {
                people.add(s.userId());
                sum += sim;
            }
        }
        return people.isEmpty() ? Evidence.NONE : new Evidence(Set.copyOf(people), sum / people.size());
    }

    /** Parecido entre dos perfiles, de 0 a 1: por tags si los dos tienen; si no, por generos. */
    static double similarity(TasteProfile a, TasteProfile b) {
        if (!a.tagWeights().isEmpty() && !b.tagWeights().isEmpty()) {
            return TagVector.cosine(a.tagWeights(), b.tagWeights());
        }
        return TagVector.cosine(a.genreWeights(), b.genreWeights());
    }
}
