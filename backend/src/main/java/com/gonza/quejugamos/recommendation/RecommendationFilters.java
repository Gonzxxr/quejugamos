package com.gonza.quejugamos.recommendation;

/**
 * Lo que el usuario pide.
 *
 * @param maxPriceArs presupuesto por persona en pesos (con impuestos); null = sin limite
 */
public record RecommendationFilters(Mode mode, boolean freeOnly, Long maxPriceArs) {

    public enum Mode {
        /** Cualquier modo que sirva para el tamano del grupo. */
        ANY,
        /** Cooperativo online. */
        COOP,
        /** Competitivo (PvP) online. */
        PVP
    }

    public static final RecommendationFilters NONE = new RecommendationFilters(Mode.ANY, false, null);

    public RecommendationFilters {
        mode = mode == null ? Mode.ANY : mode;
        if (maxPriceArs != null && maxPriceArs < 0) {
            throw new IllegalArgumentException("El presupuesto no puede ser negativo");
        }
    }
}
