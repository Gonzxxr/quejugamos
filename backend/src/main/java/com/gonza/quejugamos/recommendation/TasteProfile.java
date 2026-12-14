package com.gonza.quejugamos.recommendation;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Que le gusta a un jugador, de 0 a 1 por genero y por tag (lo que mas juega vale 1).
 *
 * <p>Cada juego jugado aporta {@code log(1 + horas)} (x1,5 si lo jugo en las ultimas dos semanas). A los generos
 * les suma eso entero; a los tags, eso por el peso del tag en ese juego. El logaritmo evita que un juego con
 * cientos de horas aplaste al resto: 650 h pesan unas 2,7 veces lo que 10 h, no 65 veces.
 */
public record TasteProfile(Map<String, Double> genreWeights, Map<String, Double> tagWeights) {

    static final double RECENT_MULTIPLIER = 1.5;

    public TasteProfile {
        genreWeights = Map.copyOf(genreWeights);
        tagWeights = Map.copyOf(tagWeights);
    }

    public static TasteProfile from(Collection<OwnedGameStats> library) {
        Map<String, Double> genres = new HashMap<>();
        Map<String, Double> tags = new HashMap<>();
        for (OwnedGameStats game : library) {
            if (game.minutes() <= 0) {
                continue;
            }
            double w = Math.log1p(game.hours()) * (game.minutesLastTwoWeeks() > 0 ? RECENT_MULTIPLIER : 1.0);
            game.genres().forEach(g -> genres.merge(g, w, Double::sum));
            game.tags().weights().forEach((t, rel) -> tags.merge(t, w * rel, Double::sum));
        }
        return new TasteProfile(normalize(genres), normalize(tags));
    }

    private static Map<String, Double> normalize(Map<String, Double> raw) {
        double max = raw.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        Map<String, Double> out = new HashMap<>();
        if (max > 0) {
            raw.forEach((k, v) -> out.put(k, v / max));
        }
        return out;
    }

    public double genreWeight(String genre) {
        return genreWeights.getOrDefault(genre, 0.0);
    }

    public double tagWeight(String tag) {
        return tagWeights.getOrDefault(tag, 0.0);
    }

    public boolean isEmpty() {
        return genreWeights.isEmpty() && tagWeights.isEmpty();
    }

    public List<String> topTags(int limit) {
        return top(tagWeights, limit);
    }

    public List<String> topGenres(int limit) {
        return top(genreWeights, limit);
    }

    private static List<String> top(Map<String, Double> weights, int limit) {
        return weights.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(limit)
                .map(Map.Entry::getKey)
                .toList();
    }
}
