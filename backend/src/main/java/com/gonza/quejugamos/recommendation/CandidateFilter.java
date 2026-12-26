package com.gonza.quejugamos.recommendation;

import com.gonza.quejugamos.catalog.GameModes;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Decide si un candidato se puede recomendar. Steam marca como "game" cosas que no son juegos (con los datos
 * reales aparecieron Wallpaper Engine y un Playtest), asi que no alcanza con mirar el tipo.
 */
public final class CandidateFilter {

    /** Generos de Steam que indican software, no un juego. */
    public static final Set<String> SOFTWARE_GENRES = Set.of(
            "utilities", "animation & modeling", "design & illustration", "video production", "audio production",
            "photo editing", "software training", "web publishing", "game development", "education", "accounting");

    private static final Pattern PLAYTEST = Pattern.compile("\\bplaytest\\b", Pattern.CASE_INSENSITIVE);

    private CandidateFilter() {
    }

    /**
     * @param group true si juegan varios: entonces tiene que ser multijugador y no solo local (el grupo juega
     *              cada uno desde su casa)
     */
    public static boolean isPlayable(Candidate c, boolean group) {
        // Solo con visor de realidad virtual: casi nadie tiene uno.
        if (c.genres().isEmpty() || c.modes().vrOnly() || PLAYTEST.matcher(c.name()).find()) {
            return false;
        }
        if (looksLikeSoftware(c.genres())) {
            return false;
        }
        return !group || playableOnlineTogether(c.modes());
    }

    public static boolean looksLikeSoftware(java.util.Collection<String> genres) {
        return genres.stream().anyMatch(g -> SOFTWARE_GENRES.contains(g.toLowerCase()));
    }

    static boolean playableOnlineTogether(GameModes m) {
        if (!m.multiplayer()) {
            return false;
        }
        boolean saysLocal = m.coopLocal() || m.pvpLocal();
        boolean saysOnline = m.coopOnline() || m.pvpOnline();
        // "Multi-player" sin mas detalle (como Counter-Strike 2) se acepta; solo se descarta lo que la tienda
        // dice que es local y nunca dice que sea online.
        return !(saysLocal && !saysOnline);
    }
}
