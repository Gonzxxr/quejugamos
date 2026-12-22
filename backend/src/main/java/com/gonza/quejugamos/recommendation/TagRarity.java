package com.gonza.quejugamos.recommendation;

import java.util.Map;

/**
 * Cuanto dice un tag sobre un gusto segun que tan comun es en el catalogo (la idea de TF-IDF): "Action" esta en
 * la mitad de los juegos y casi no distingue nada; "Roguelike" esta en pocos y dice mucho.
 *
 * <p>{@code peso = ln(juegos con tags / juegos con ese tag)}, con un piso para que un tag que esta en todos siga
 * contando algo. Un tag que no aparece en el catalogo cuenta como si estuviera en un solo juego.
 *
 * <p>Con menos de {@value #MIN_GAMES} juegos la frecuencia no dice nada (por ejemplo, un catalogo recien
 * cargado), y todos los tags pesan 1.
 */
public final class TagRarity {

    static final int MIN_GAMES = 200;
    static final double FLOOR = 0.1;
    /**
     * Desde aca un tag es generico: esta en mas de esta parte del catalogo ("Action", "Indie", "Adventure", 44-45% al
     * 22 dic 2026) y como motivo no dice nada (D-42).
     */
    static final double BROAD_SHARE = 0.2;
    public static final TagRarity UNIFORM = new TagRarity(Map.of(), 0);

    private final Map<String, Integer> gamesWithTag;
    private final int games;

    private TagRarity(Map<String, Integer> gamesWithTag, int games) {
        this.gamesWithTag = Map.copyOf(gamesWithTag);
        this.games = games;
    }

    /**
     * @param gamesWithTag tag a cantidad de juegos que lo tienen
     * @param games        cantidad de juegos con al menos un tag
     */
    public static TagRarity of(Map<String, Integer> gamesWithTag, int games) {
        return games < MIN_GAMES ? UNIFORM : new TagRarity(gamesWithTag, games);
    }

    /** Si el tag esta en tantos juegos que no distingue nada. Sin catalogo suficiente, ninguno lo es. */
    public boolean broad(String tag) {
        if (games < MIN_GAMES) {
            return false;
        }
        return gamesWithTag.getOrDefault(tag, 0) > BROAD_SHARE * games;
    }

    public double weight(String tag) {
        if (games < MIN_GAMES) {
            return 1.0;
        }
        int df = Math.max(1, Math.min(games, gamesWithTag.getOrDefault(tag, 1)));
        return Math.max(FLOOR, Math.log((double) games / df));
    }
}
