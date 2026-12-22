package com.gonza.quejugamos.recommendation;

import java.util.Set;

/**
 * Lo que un jugador tiene de un juego: nombre, generos, tags y cuanto lo jugo.
 *
 * @param rawTags los tags con votos relativos al principal, sin rareza: cuanto pesa cada uno en el juego (D-42)
 */
public record OwnedGameStats(
        long gameId, String name, Set<String> genres, TagVector tags, int minutes, int minutesLastTwoWeeks,
        TagVector rawTags) {

    public OwnedGameStats {
        genres = Set.copyOf(genres);
        tags = tags == null ? TagVector.EMPTY : tags;
        rawTags = rawTags == null ? tags : rawTags;
    }

    /** Sin tags crudos aparte: valen los mismos tags. */
    public OwnedGameStats(long gameId, String name, Set<String> genres, TagVector tags, int minutes, int minutesLastTwoWeeks) {
        this(gameId, name, genres, tags, minutes, minutesLastTwoWeeks, null);
    }

    public double hours() {
        return minutes / 60.0;
    }
}
