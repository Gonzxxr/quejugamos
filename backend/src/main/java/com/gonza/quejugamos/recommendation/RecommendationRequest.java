package com.gonza.quejugamos.recommendation;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * Filtros que manda la app (query params en modo solo, cuerpo JSON en una sala).
 *
 * @param maxPriceArs presupuesto por persona, en pesos con impuestos; vacio = sin limite
 * @param limit       cuantos juegos: los 3 principales y, si se piden mas, la lista larga; vacio = 3
 * @param runsOnly    sacar lo que no corre en la PC de alguno; vacio = mostrarlo con aviso (D-17)
 * @param styles      estilos (roguelike, granja...); varios = cualquiera de ellos
 * @param ownership   NEW (vacio), ALL_OWN o SOME_OWN (D-23)
 */
public record RecommendationRequest(
        RecommendationFilters.Mode mode,
        Boolean freeOnly,
        @PositiveOrZero @Max(100_000_000) Long maxPriceArs,
        @Min(RecommendationService.COUNT) @Max(RecommendationService.MAX_COUNT) Integer limit,
        Boolean runsOnly,
        @Size(max = 19) java.util.List<Style> styles,
        RecommendationFilters.Ownership ownership) {

    public int limitOrDefault() {
        return limit == null ? RecommendationService.COUNT : limit;
    }

    public RecommendationFilters toFilters() {
        return new RecommendationFilters(mode, Boolean.TRUE.equals(freeOnly), maxPriceArs, Boolean.TRUE.equals(runsOnly),
                styles == null ? java.util.Set.of() : java.util.Set.copyOf(styles), ownership);
    }
}
