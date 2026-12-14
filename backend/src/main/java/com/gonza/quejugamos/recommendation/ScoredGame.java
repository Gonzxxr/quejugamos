package com.gonza.quejugamos.recommendation;

import java.util.List;
import java.util.Map;

/**
 * Un juego recomendado.
 *
 * @param score        puntaje del grupo, de 0 a 1
 * @param playerScores puntaje de cada integrante (por id de usuario), de 0 a 1
 * @param reasons      por que se recomienda, en texto para mostrar
 */
public record ScoredGame(Candidate game, double score, Map<Long, Double> playerScores, List<String> reasons) {
}
