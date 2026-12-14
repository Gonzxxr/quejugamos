package com.gonza.quejugamos.recommendation;

import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("web")
public class RecommendationController {

    private final RecommendationService recommendations;

    public RecommendationController(RecommendationService recommendations) {
        this.recommendations = recommendations;
    }

    /** Que jugar solo. {@code freeOnly}: solo juegos gratis. */
    @GetMapping("/api/v1/me/recommendations")
    public RecommendationResult solo(
            @AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "false") boolean freeOnly) {
        return recommendations.solo(Long.parseLong(jwt.getSubject()), freeOnly);
    }
}
