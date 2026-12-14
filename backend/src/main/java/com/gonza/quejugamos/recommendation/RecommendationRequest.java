package com.gonza.quejugamos.recommendation;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * Filtros que manda la app (query params en modo solo, cuerpo JSON en una sala).
 *
 * @param maxPriceArs presupuesto por persona, en pesos con impuestos; vacio = sin limite
 */
public record RecommendationRequest(
        RecommendationFilters.Mode mode, Boolean freeOnly, @PositiveOrZero @Max(100_000_000) Long maxPriceArs) {

    public RecommendationFilters toFilters() {
        return new RecommendationFilters(mode, Boolean.TRUE.equals(freeOnly), maxPriceArs);
    }
}
