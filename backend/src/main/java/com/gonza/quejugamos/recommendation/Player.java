package com.gonza.quejugamos.recommendation;

import java.util.Map;

/**
 * Un integrante del grupo (o el usuario solo), con su biblioteca indexada por id de juego.
 *
 * @param hardware su PC en niveles; null si no dio permiso para usarla (D-17)
 */
public record Player(long userId, String displayName, Map<Long, OwnedGameStats> library, TasteProfile taste, Hardware hardware) {

    public Player {
        library = Map.copyOf(library);
    }

    public static Player of(long userId, String displayName, Map<Long, OwnedGameStats> library) {
        // El software (Wallpaper Engine y similares) no dice nada de que juegos le gustan: se deja afuera del gusto.
        return new Player(userId, displayName, library, TasteProfile.from(library.values().stream()
                .filter(g -> !CandidateFilter.looksLikeSoftware(g.genres()))
                .toList()), null);
    }

    public Player withHardware(Hardware hw) {
        return new Player(userId, displayName, library, taste, hw);
    }

    public boolean owns(long gameId) {
        return library.containsKey(gameId);
    }
}
