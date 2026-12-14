package com.gonza.quejugamos.recommendation;

/**
 * Lo que el usuario pide.
 *
 * @param maxPriceArs presupuesto por persona en pesos (con impuestos); null = sin limite
 * @param runsOnly    sacar lo que no corre en la PC de alguno (por defecto se muestra con aviso, D-17)
 */
public record RecommendationFilters(Mode mode, boolean freeOnly, Long maxPriceArs, boolean runsOnly) {

    public RecommendationFilters(Mode mode, boolean freeOnly, Long maxPriceArs) {
        this(mode, freeOnly, maxPriceArs, false);
    }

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
