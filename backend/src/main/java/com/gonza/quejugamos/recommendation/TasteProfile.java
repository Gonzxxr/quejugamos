package com.gonza.quejugamos.recommendation;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Cuanto le gusta cada genero a un jugador, de 0 a 1 (el genero que mas juega vale 1).
 *
 * <p>Cada juego aporta {@code log(1 + horas)} a cada uno de sus generos. El logaritmo evita que un solo
 * juego con cientos de horas aplaste todo lo demas: 650 h pesan unas 2,7 veces lo que 10 h, no 65 veces.
 * Lo jugado en las ultimas dos semanas pesa un 50% mas, porque dice que le gusta ahora.
 */
public record TasteProfile(Map<String, Double> weights) {

    static final double RECENT_MULTIPLIER = 1.5;

    public TasteProfile {
        weights = Map.copyOf(weights);
    }

    public static TasteProfile from(Collection<OwnedGameStats> library) {
        Map<String, Double> raw = new HashMap<>();
        for (OwnedGameStats game : library) {
            if (game.minutes() <= 0) {
                continue;
            }
            double contribution = Math.log1p(game.hours()) * (game.minutesLastTwoWeeks() > 0 ? RECENT_MULTIPLIER : 1.0);
            for (String genre : game.genres()) {
                raw.merge(genre, contribution, Double::sum);
            }
        }
        double max = raw.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        Map<String, Double> normalized = new HashMap<>();
        if (max > 0) {
            raw.forEach((genre, value) -> normalized.put(genre, value / max));
        }
        return new TasteProfile(normalized);
    }

    public double weight(String genre) {
        return weights.getOrDefault(genre, 0.0);
    }

    public boolean isEmpty() {
        return weights.isEmpty();
    }

    /** Los generos favoritos, del mas al menos jugado. */
    public List<String> topGenres(int limit) {
        return weights.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(limit)
                .map(Map.Entry::getKey)
                .toList();
    }
}
