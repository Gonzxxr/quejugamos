package com.gonza.quejugamos.recommendation;

import java.util.List;

/**
 * Lo que recibe la app.
 *
 * @param message explicacion para mostrar cuando hay menos de 3 juegos o ninguno; null si esta todo bien
 */
public record RecommendationResult(long id, String mode, List<Item> items, String message) {

    /**
     * @param steamAppId el numero del juego en Steam, para abrirlo; null si no se conoce
     * @param ownedBy integrantes que ya lo tienen (no lo pagan)
     */
    public record Item(
            long gameId,
            String steamAppId,
            String name,
            String coverUrl,
            List<String> genres,
            List<String> tags,
            Price price,
            List<String> ownedBy,
            double score,
            List<String> reasons,
            List<PlayerScore> players,
            List<PlayerFit> hardware) {

        /** Sin nada de esa persona (D-46). Las listas pueden faltar en resultados guardados por versiones viejas. */
        Item without(long userId) {
            return new Item(gameId, steamAppId, name, coverUrl, genres, tags, price, List.of(), score, List.of(),
                    players == null ? List.of() : players.stream().filter(p -> p.userId() != userId).toList(),
                    hardware == null ? List.of() : hardware.stream().filter(h -> h.userId() != userId).toList());
        }
    }

    /**
     * Si corre en la PC de un integrante (D-17). Solo aparecen los que tienen la PC cargada y si se conocen los requisitos.
     *
     * @param fit RUNS (corre), TIGHT (puede andar justo) o NO (no llega)
     */
    public record PlayerFit(long userId, String fit) {
    }

    /**
     * @param usdCents null si es gratis
     * @param ars      estimacion con impuestos; null si es gratis o falta la cotizacion
     */
    public record Price(boolean free, Integer usdCents, Integer discountPercent, Long ars) {
    }

    public record PlayerScore(long userId, String displayName, double score) {
    }
}
