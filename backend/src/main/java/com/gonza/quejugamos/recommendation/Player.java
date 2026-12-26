package com.gonza.quejugamos.recommendation;

import java.util.HashMap;
import java.util.Map;

/**
 * Un integrante del grupo (o el usuario solo), con su biblioteca indexada por id de juego.
 *
 * @param favorites los juegos que dijo que le gustan (D-50). No son suyos: no cuentan para "lo tiene"
 * @param tasted    de donde sale su gusto: la biblioteca, mas los favoritos mientras Steam diga poco de lo que juega
 * @param hardware  su PC en niveles; null si no dio permiso para usarla (D-17)
 */
public record Player(long userId, String displayName, Map<Long, OwnedGameStats> library, Map<Long, OwnedGameStats> favorites,
        Map<Long, OwnedGameStats> tasted, TasteProfile taste, Hardware hardware) {

    /** Con esta cantidad de juegos jugados de verdad (mas de 2 horas), el gusto sale solo de Steam. */
    static final int PLAYED_GAMES_TO_IGNORE_FAVORITES = 3;
    /** Cuanto pesa un favorito: como un juego de 20 horas, todos por igual. Es solo un peso, nunca se muestra. */
    static final int FAVORITE_MINUTES = 20 * 60;

    public Player {
        library = Map.copyOf(library);
        favorites = Map.copyOf(favorites);
        tasted = Map.copyOf(tasted);
    }

    public static Player of(long userId, String displayName, Map<Long, OwnedGameStats> library) {
        return of(userId, displayName, library, Map.of());
    }

    public static Player of(long userId, String displayName, Map<Long, OwnedGameStats> library,
            Map<Long, OwnedGameStats> favorites) {
        Map<Long, OwnedGameStats> tasted = new HashMap<>(library);
        if (favoritesCount(library)) {
            // Si ademas lo jugo mas que eso, valen sus horas.
            favorites.forEach((id, f) -> tasted.merge(id, f, (own, fav) -> own.minutes() >= fav.minutes() ? own : fav));
        }
        // El software (Wallpaper Engine y similares) no dice nada de que juegos le gustan: se deja afuera del gusto.
        return new Player(userId, displayName, library, favorites, tasted, TasteProfile.from(tasted.values().stream()
                .filter(g -> !CandidateFilter.looksLikeSoftware(g.genres()))
                .toList()), null);
    }

    /** Si con esta biblioteca los favoritos todavia cuentan: Steam dice poco de lo que juega. */
    private static boolean favoritesCount(Map<Long, OwnedGameStats> library) {
        return library.values().stream()
                .filter(g -> g.minutes() > RecommendationEngine.NEW_GAME_MAX_MINUTES
                        && !CandidateFilter.looksLikeSoftware(g.genres()))
                .count() < PLAYED_GAMES_TO_IGNORE_FAVORITES;
    }

    public boolean favoritesCount() {
        return favoritesCount(library);
    }

    public Player withHardware(Hardware hw) {
        return new Player(userId, displayName, library, favorites, tasted, taste, hw);
    }

    public boolean owns(long gameId) {
        return library.containsKey(gameId);
    }

    /** Si ese juego cuenta en su gusto porque lo eligio, y no por horas de Steam: entonces no hay horas para mostrar. */
    boolean likesByChoice(long gameId) {
        return favorites.containsKey(gameId) && tasted.get(gameId) == favorites.get(gameId);
    }

    /** Si parte de su gusto sale de los favoritos. */
    boolean usesFavorites() {
        return favorites.keySet().stream().anyMatch(this::likesByChoice);
    }
}
