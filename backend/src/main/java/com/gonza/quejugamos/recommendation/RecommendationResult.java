package com.gonza.quejugamos.recommendation;

import java.util.List;

/**
 * Lo que recibe la app.
 *
 * @param message explicacion para mostrar cuando hay menos de 3 juegos o ninguno; null si esta todo bien
 */
public record RecommendationResult(long id, String mode, List<Item> items, String message) {

    public record Item(
            long gameId,
            String name,
            String coverUrl,
            boolean free,
            List<String> genres,
            double score,
            List<String> reasons,
            List<PlayerScore> players) {
    }

    public record PlayerScore(long userId, String displayName, double score) {
    }
}
