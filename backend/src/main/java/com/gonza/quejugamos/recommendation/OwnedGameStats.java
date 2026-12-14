package com.gonza.quejugamos.recommendation;

import java.util.Set;

/** Lo que un jugador tiene de un juego: nombre, generos, tags y cuanto lo jugo. */
public record OwnedGameStats(
        long gameId, String name, Set<String> genres, TagVector tags, int minutes, int minutesLastTwoWeeks) {

    public OwnedGameStats {
        genres = Set.copyOf(genres);
        tags = tags == null ? TagVector.EMPTY : tags;
    }

    public double hours() {
        return minutes / 60.0;
    }
}
