package com.gonza.quejugamos.recommendation;

import com.gonza.quejugamos.catalog.GameModes;
import java.util.Set;

/** Un juego que podria recomendarse, con lo que el motor necesita saber de el. */
public record Candidate(
        long gameId,
        String name,
        boolean free,
        String coverUrl,
        Integer metacriticScore,
        Set<String> genres,
        GameModes modes) {

    public Candidate {
        genres = Set.copyOf(genres);
    }
}
