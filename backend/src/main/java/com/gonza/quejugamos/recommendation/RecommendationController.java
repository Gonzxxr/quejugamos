package com.gonza.quejugamos.recommendation;

import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("web")
public class RecommendationController {

    private final RecommendationService recommendations;

    public RecommendationController(RecommendationService recommendations) {
        this.recommendations = recommendations;
    }

    /**
     * Juegos nuevos para probar. Filtros opcionales: {@code mode=ANY|COOP|PVP}, {@code freeOnly=true},
     * {@code maxPriceArs=15000}, {@code limit=15} (de 3 a 48; por defecto 3), {@code styles=ROGUELIKE,FARMING}.
     */
    public record StyleOption(String id, String label) {
    }

    /** Los estilos para filtrar, con su nombre para mostrar (la app no tiene una copia propia). */
    @GetMapping("/api/v1/styles")
    public java.util.List<StyleOption> styles() {
        return java.util.Arrays.stream(Style.values()).map(s -> new StyleOption(s.name(), s.label())).toList();
    }

    @GetMapping("/api/v1/me/recommendations")
    public RecommendationResult solo(@AuthenticationPrincipal Jwt jwt, @Valid RecommendationRequest request) {
        return recommendations.solo(Long.parseLong(jwt.getSubject()), request.toFilters(), request.limitOrDefault());
    }
}
