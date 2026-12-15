package com.gonza.quejugamos.metrics;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Un caso de la metrica: una persona y un juego que abrio o eligio (D-19). Si lo abrio en varias recomendaciones,
 * cuenta una vez, desde la primera.
 *
 * @param chosen          true si su grupo lo eligio con "¡Jugamos este!" (si no, solo lo abrio en Steam)
 * @param reachedOn       primer dia en que paso las 2 horas dentro de la ventana; null si no
 * @param minutesNow      minutos jugados desde que lo eligio (sin contar los que ya tenia; 0 si no lo tiene)
 * @param groupRecommendationId la recomendacion de grupo en la que lo eligieron; null si no
 */
public record MetricCase(
        long userId, String userName, long gameId, String gameName, Instant acceptedAt, boolean chosen,
        LocalDate reachedOn, int minutesNow, Long groupRecommendationId) {
}
