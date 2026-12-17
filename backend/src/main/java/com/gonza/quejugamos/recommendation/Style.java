package com.gonza.quejugamos.recommendation;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Estilos para filtrar ("quiero un roguelike", "algo de granja"). Cada uno agrupa los tags de la comunidad de Steam
 * que lo describen, tal como vienen escritos ("Rogue-like", "Rogue-lite", "Farming Sim"...). Pedido de Gonza.
 */
public enum Style {
    ROGUELIKE("Roguelike", "Rogue-like", "Rogue-lite", "Action Roguelike", "Roguelike Deckbuilder", "Traditional Roguelike"),
    FARMING("Granja", "Farming Sim", "Farming", "Agriculture"),
    COZY("Relajados", "Relaxing", "Cozy", "Wholesome"),
    SURVIVAL("Supervivencia", "Survival", "Open World Survival Craft"),
    SOULSLIKE("Souls-like", "Souls-like"),
    HORROR("Terror", "Horror", "Psychological Horror", "Survival Horror"),
    /**
     * La comunidad vota "Strategy" casi parejo con todo lo demas, asi que el tag solo traia JRPGs (Persona 5 Royal),
     * terror (Ultimate Custom Night) o shooters (World of Tanks). Se pide ademas el genero "Strategy" que pone el
     * estudio en Steam: saca 50 de 619 juegos del catalogo y casi todos eran ruido.
     */
    STRATEGY("Estrategia", "Strategy", "Turn-Based Strategy", "Grand Strategy", "Strategy RPG", "RTS", "4X") {
        @Override
        String requiredGenre() {
            return "Strategy";
        }
    },
    BUILDING("Construcción", "Building", "Base-Building", "City Builder", "Automation", "Colony Sim"),
    SHOOTER("Shooters", "FPS", "Shooter", "Third-Person Shooter", "Hero Shooter", "Arena Shooter", "Looter Shooter",
            "Extraction Shooter", "Boomer Shooter"),
    RPG("Rol", "RPG", "Action RPG", "JRPG", "CRPG", "Party-Based RPG"),
    OPEN_WORLD("Mundo abierto", "Open World"),
    STORY("Con historia", "Story Rich"),
    PLATFORMER("Plataformas", "Platformer", "2D Platformer", "3D Platformer", "Precision Platformer", "Metroidvania"),
    PUZZLE("Puzzles", "Puzzle", "Puzzle-Platformer"),
    CARDS("Cartas", "Card Game", "Deckbuilding", "Card Battler", "Roguelike Deckbuilder", "Trading Card Game"),
    /** Idle y clickers (Melvor Idle, Leaf Blower Revolution). Sin "Automation": eso es Factorio, va en construcción. */
    INCREMENTAL("Incrementales", "Incremental", "Idler", "Clicker"),
    FIGHTING("Pelea", "Fighting", "2D Fighter", "3D Fighter"),
    RACING("Carreras", "Racing", "Combat Racing"),
    SPORTS("Deportes", "Sports", "Football (Soccer)"),
    PARTY("Para juntadas", "Party Game", "Party");

    /**
     * Un tag cuenta como estilo del juego si tiene al menos la mitad de los votos de su tag principal. Se mira con
     * los votos crudos, no con el peso por rareza del gusto (D-14): con ese, un tag raro poco votado pesaba fuerte y
     * "Granja" traia Crime Scene Cleaner o "Carreras" traia GTA V.
     */
    static final double STRONG_TAG = 0.5;

    private final String label;
    private final Set<String> tags;

    Style(String label, String... tags) {
        this.label = label;
        this.tags = Set.of(tags).stream().map(t -> t.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
    }

    /** Los estilos de un juego segun sus tags con votos crudos y sus generos de Steam. */
    public static Set<Style> of(TagVector rawTags, Set<String> genres) {
        java.util.EnumSet<Style> out = java.util.EnumSet.noneOf(Style.class);
        for (Style s : values()) {
            if (s.matches(rawTags, genres)) {
                out.add(s);
            }
        }
        return Set.copyOf(out);
    }

    public String label() {
        return label;
    }

    /** El genero de Steam que el juego tambien tiene que tener, o null si alcanza con los tags. */
    String requiredGenre() {
        return null;
    }

    /**
     * Si el juego es de este estilo.
     *
     * @param rawTags los tags con votos relativos al principal (sin rareza)
     * @param genres  los generos de Steam del juego
     */
    public boolean matches(TagVector rawTags, Set<String> genres) {
        String genre = requiredGenre();
        if (genre != null && genres.stream().noneMatch(genre::equalsIgnoreCase)) {
            return false;
        }
        return rawTags.weights().entrySet().stream()
                .anyMatch(e -> e.getValue() >= STRONG_TAG && tags.contains(e.getKey().toLowerCase(Locale.ROOT)));
    }
}

