package com.gonza.quejugamos.recommendation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Los tags de un juego como vector: cada tag vale sus votos relativos al mas votado (el tag principal vale 1).
 * "Roguelike" con 1200 votos en un juego cuyo tag mas votado tiene 1224 vale 0,98; "2D" con 60 vale 0,05.
 */
public record TagVector(Map<String, Double> weights) {

    /** Tags que cuentan por juego: los de abajo suelen ser ruido ("Singleplayer", "Great Soundtrack"). */
    public static final int MAX_TAGS = 15;

    /**
     * Tags que dicen como se juega o como se vende, no que tipo de juego es. El modo ya lo cubren los filtros y su
     * propio motivo ("Cooperativo online"); con los datos reales, "Multiplayer" y "Singleplayer" aparecian como
     * "lo que mas jugas" en casi todas las recomendaciones.
     */
    public static final Set<String> NOT_TASTE = Set.of(
            "singleplayer", "multiplayer", "co-op", "online co-op", "local co-op", "local multiplayer",
            "split screen", "pvp", "online pvp", "massively multiplayer", "free to play", "early access",
            "vr", "asymmetric vr", "controller", "great soundtrack", "steam achievements");
    public static final TagVector EMPTY = new TagVector(Map.of());

    public TagVector {
        weights = Collections.unmodifiableMap(new LinkedHashMap<>(weights));
    }

    /** @param votes tag a votos, en cualquier orden */
    public static TagVector fromVotes(Map<String, Integer> votes) {
        int max = votes.entrySet().stream()
                .filter(e -> !NOT_TASTE.contains(e.getKey().toLowerCase()))
                .mapToInt(Map.Entry::getValue).max().orElse(0);
        if (max <= 0) {
            return EMPTY;
        }
        Map<String, Double> w = new LinkedHashMap<>();
        votes.entrySet().stream()
                .filter(e -> e.getValue() > 0 && !NOT_TASTE.contains(e.getKey().toLowerCase()))
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(MAX_TAGS)
                .forEach(e -> w.put(e.getKey(), e.getValue() / (double) max));
        return new TagVector(w);
    }

    /** Cada tag multiplicado por su rareza en el catalogo, y vuelto a escalar para que el mas fuerte valga 1. */
    public TagVector weighted(TagRarity rarity) {
        if (weights.isEmpty()) {
            return this;
        }
        Map<String, Double> raw = new LinkedHashMap<>();
        weights.forEach((tag, w) -> raw.put(tag, w * rarity.weight(tag)));
        double max = raw.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        if (max <= 0) {
            return EMPTY;
        }
        Map<String, Double> out = new LinkedHashMap<>();
        raw.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .forEach(e -> out.put(e.getKey(), e.getValue() / max));
        return new TagVector(out);
    }

    public boolean isEmpty() {
        return weights.isEmpty();
    }

    /** Similitud coseno, de 0 (nada en comun) a 1 (mismos tags con el mismo peso). */
    public static double cosine(Map<String, Double> a, Map<String, Double> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        double dot = 0;
        for (Map.Entry<String, Double> e : a.entrySet()) {
            Double other = b.get(e.getKey());
            if (other != null) {
                dot += e.getValue() * other;
            }
        }
        double na = Math.sqrt(a.values().stream().mapToDouble(v -> v * v).sum());
        double nb = Math.sqrt(b.values().stream().mapToDouble(v -> v * v).sum());
        return na == 0 || nb == 0 ? 0 : dot / (na * nb);
    }

    public double cosine(TagVector other) {
        return cosine(weights, other.weights);
    }
}
