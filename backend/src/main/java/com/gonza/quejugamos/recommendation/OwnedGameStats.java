package com.gonza.quejugamos.recommendation;

import java.util.Set;

/** Lo que un jugador tiene de un juego: sus generos y cuanto lo jugo. */
public record OwnedGameStats(long gameId, Set<String> genres, int minutes, int minutesLastTwoWeeks) {

    public OwnedGameStats {
        genres = Set.copyOf(genres);
    }

    public double hours() {
        return minutes / 60.0;
    }
}
