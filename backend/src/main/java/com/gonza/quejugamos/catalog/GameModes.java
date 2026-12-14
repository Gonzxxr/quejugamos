package com.gonza.quejugamos.catalog;

import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Modos de juego derivados de las categorias de la plataforma.
 *
 * <p>Ojo con la semantica: {@code coopOnline}, {@code coopLocal}, {@code pvpOnline} y {@code pvpLocal} solo
 * son true si la plataforma lo dice explicitamente. Un "Co-op" sin calificar activa {@code coop} pero no
 * {@code coopOnline}, y un juego "Multi-player" puede no tener ningun PvP ni Co-op (por ejemplo, Counter-Strike 2).
 *
 * @param vrOnly solo se juega con un visor de realidad virtual (categoria "VR Only"). "VR Supported" no cuenta:
 *               esos juegos tambien se juegan en pantalla.
 */
public record GameModes(
        boolean singleplayer,
        boolean multiplayer,
        boolean coop,
        boolean coopOnline,
        boolean coopLocal,
        boolean pvp,
        boolean pvpOnline,
        boolean pvpLocal,
        boolean vrOnly) {

    /** Sin realidad virtual: el caso de casi todos los juegos. */
    public GameModes(boolean singleplayer, boolean multiplayer, boolean coop, boolean coopOnline, boolean coopLocal,
            boolean pvp, boolean pvpOnline, boolean pvpLocal) {
        this(singleplayer, multiplayer, coop, coopOnline, coopLocal, pvp, pvpOnline, pvpLocal, false);
    }

    public static GameModes fromCategories(Collection<String> categories) {
        Set<String> c = categories.stream().map(s -> s.toLowerCase().strip()).collect(Collectors.toSet());

        boolean coopOnline = c.contains("online co-op");
        boolean coopLocal = c.contains("shared/split screen co-op") || c.contains("lan co-op");
        boolean coop = coopOnline || coopLocal || c.contains("co-op");
        boolean pvpOnline = c.contains("online pvp");
        boolean pvpLocal = c.contains("shared/split screen pvp") || c.contains("lan pvp");
        boolean pvp = pvpOnline || pvpLocal || c.contains("pvp");
        // Cualquier modo cooperativo o PvP implica multijugador aunque la plataforma no ponga "Multi-player".
        boolean multiplayer = c.contains("multi-player") || c.contains("mmo") || coop || pvp;

        return new GameModes(c.contains("single-player"), multiplayer, coop, coopOnline, coopLocal, pvp, pvpOnline, pvpLocal,
                c.contains("vr only"));
    }
}
