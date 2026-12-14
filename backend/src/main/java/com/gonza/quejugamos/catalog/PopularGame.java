package com.gonza.quejugamos.catalog;

/**
 * Un juego de un listado de popularidad.
 *
 * @param ownersEstimate limite inferior del rango de duenos que publica la fuente
 */
public record PopularGame(String externalId, String name, long ownersEstimate, int positiveReviews, int negativeReviews) {
}
