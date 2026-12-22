package com.gonza.quejugamos.recommendation;

import com.gonza.quejugamos.catalog.GameModes;
import java.util.Set;

/**
 * Un juego que podria recomendarse.
 *
 * @param priceUsdCents   precio actual en la region; null si es gratis, no se vende o todavia no se conoce
 * @param priceArs        el mismo precio en pesos con impuestos; null si no hay precio o cotizacion
 * @param positiveReviews null si no se conocen las resenas
 * @param specs           requisitos minimos en niveles; null si no se conocen (D-17)
 * @param styles          estilos del juego (roguelike, granja...) segun los votos crudos de la comunidad
 * @param rawTags         los tags con votos relativos al principal, sin rareza: cuanto pesa cada uno en el juego (D-41)
 */
public record Candidate(
        long gameId,
        String name,
        boolean free,
        String coverUrl,
        Integer metacriticScore,
        Set<String> genres,
        TagVector tags,
        GameModes modes,
        Integer priceUsdCents,
        Integer discountPercent,
        Long priceArs,
        Integer positiveReviews,
        Integer negativeReviews,
        MinSpecs specs,
        Set<Style> styles,
        TagVector rawTags) {

    public Candidate {
        genres = Set.copyOf(genres);
        tags = tags == null ? TagVector.EMPTY : tags;
        // Sin votos crudos (tests y datos viejos), se toman los tags tal como vienen.
        rawTags = rawTags == null ? tags : rawTags;
        // Sin estilos calculados desde los votos crudos, se toman de los tags tal como vienen.
        styles = styles == null ? Style.of(tags, genres) : Set.copyOf(styles);
    }

    /** Sin tags crudos aparte: valen los mismos tags. */
    public Candidate(long gameId, String name, boolean free, String coverUrl, Integer metacriticScore, Set<String> genres,
            TagVector tags, GameModes modes, Integer priceUsdCents, Integer discountPercent, Long priceArs,
            Integer positiveReviews, Integer negativeReviews, MinSpecs specs, Set<Style> styles) {
        this(gameId, name, free, coverUrl, metacriticScore, genres, tags, modes, priceUsdCents, discountPercent, priceArs,
                positiveReviews, negativeReviews, specs, styles, null);
    }

    /** Sin requisitos conocidos. */
    public Candidate(long gameId, String name, boolean free, String coverUrl, Integer metacriticScore, Set<String> genres,
            TagVector tags, GameModes modes, Integer priceUsdCents, Integer discountPercent, Long priceArs,
            Integer positiveReviews, Integer negativeReviews) {
        this(gameId, name, free, coverUrl, metacriticScore, genres, tags, modes, priceUsdCents, discountPercent, priceArs,
                positiveReviews, negativeReviews, null, null);
    }

    public Candidate withPriceArs(Long ars) {
        return new Candidate(gameId, name, free, coverUrl, metacriticScore, genres, tags, modes, priceUsdCents,
                discountPercent, ars, positiveReviews, negativeReviews, specs, styles, rawTags);
    }

    public Candidate withSpecs(MinSpecs minSpecs) {
        return new Candidate(gameId, name, free, coverUrl, metacriticScore, genres, tags, modes, priceUsdCents,
                discountPercent, priceArs, positiveReviews, negativeReviews, minSpecs, styles, rawTags);
    }

    public int totalReviews() {
        return (positiveReviews == null ? 0 : positiveReviews) + (negativeReviews == null ? 0 : negativeReviews);
    }

    /**
     * Calidad de 0 a 1: limite inferior de Wilson al 95% de la proporcion de resenas positivas. Castiga a los juegos
     * con pocas resenas: 9 de 10 positivas puntua menos que 900 de 1000. Sin resenas, 0.
     */
    public double quality() {
        int n = totalReviews();
        if (n == 0) {
            return 0;
        }
        double p = (positiveReviews == null ? 0 : positiveReviews) / (double) n;
        double z = 1.96;
        double z2 = z * z;
        return (p + z2 / (2 * n) - z * Math.sqrt((p * (1 - p) + z2 / (4 * n)) / n)) / (1 + z2 / n);
    }
}
