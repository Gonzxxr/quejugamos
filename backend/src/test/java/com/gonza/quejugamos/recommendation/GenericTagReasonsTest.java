package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.Fixtures.COOP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.game;
import static com.gonza.quejugamos.recommendation.Fixtures.played;
import static com.gonza.quejugamos.recommendation.Fixtures.player;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * "Tiene lo que más jugás" sin tags genericos y con el juego de donde sale el gusto (D-42). La rareza es la de un
 * catalogo de 200 juegos: "Action" esta en la mitad, "Strategy" en 15%, "Grand Strategy" en 2%.
 */
class GenericTagReasonsTest {

    static final TagRarity CATALOG = TagRarity.of(Map.of(
            "Action", 100, "Strategy", 30, "Grand Strategy", 4, "Roguelike", 10, "Cards", 10, "Metroidvania", 6, "Third Person", 20), 200);

    static List<String> reasons(List<Player> players, Candidate c, TagRarity rarity) {
        return RecommendationEngine.recommend(players, List.of(c), RecommendationFilters.NONE, 1, SocialProof.NONE,
                GameEmbeddings.NONE, EmbeddingTaste::of, rarity).get(0).reasons();
    }

    static String favourite(List<String> reasons) {
        return reasons.stream().filter(r -> r.startsWith("Tiene lo que más")).findFirst().orElse(null);
    }

    @Test
    void aBroadTagIsNotAReason() {
        Candidate played = game(1, "Jugado", COOP_ONLINE, TagVector.fromVotes(Map.of("Action", 1000, "Roguelike", 400, "Racing", 1000)), "Action");
        // Tags de mas en el candidato para que no sea "Parecido a" (coseno por tags < 0,5) y se vea el juego de ancla.
        Candidate c = game(2, "Nuevo", COOP_ONLINE,
                TagVector.fromVotes(Map.of("Action", 1000, "Roguelike", 900, "Deckbuilder", 900, "Fantasy", 900, "Turn-Based", 900)), "Action");
        Player p = player(1, "Gonza", played(played, 50));

        assertThat(favourite(reasons(List.of(p), c, CATALOG))).isEqualTo("Tiene lo que más jugás: Roguelike, como en Jugado (50 horas)");
        // Sin datos del catalogo, como antes: todos los tags cuentan.
        assertThat(favourite(reasons(List.of(p), c, TagRarity.UNIFORM))).contains("Action");
    }

    @Test
    void onlyBroadTagsMeansNoFavouriteReason() {
        Candidate played = game(1, "Jugado", COOP_ONLINE, TagVector.fromVotes(Map.of("Action", 1000)), "Action");
        Candidate c = game(2, "Nuevo", COOP_ONLINE, TagVector.fromVotes(Map.of("Action", 1000, "Cards", 900)), "Action");

        assertThat(favourite(reasons(List.of(player(1, "Gonza", played(played, 50))), c, CATALOG))).isNull();
    }

    @Test
    void theRarerTagGoesFirst() {
        Candidate played = game(1, "EU4", COOP_ONLINE, TagVector.fromVotes(Map.of("Strategy", 1000, "Grand Strategy", 1000)), "Strategy");
        Candidate c = game(2, "Stellaris", COOP_ONLINE, TagVector.fromVotes(Map.of("Strategy", 1000, "Grand Strategy", 900, "Space", 900)), "Strategy");
        Player p = player(1, "Gonza", played(played, 700));

        assertThat(favourite(reasons(List.of(p), c, CATALOG))).startsWith("Tiene lo que más jugás: Grand Strategy, Strategy");
        assertThat(favourite(reasons(List.of(p), c, TagRarity.UNIFORM))).startsWith("Tiene lo que más jugás: Strategy, Grand Strategy");
    }

    @Test
    void inAGroupItSaysWhoPlayedTheAnchorGame() {
        Candidate hollow = game(1, "Hollow Knight", COOP_ONLINE, TagVector.fromVotes(Map.of("Metroidvania", 1000, "Platformer", 900)), "Action");
        Candidate racing = game(2, "Carreras", COOP_ONLINE, TagVector.fromVotes(Map.of("Metroidvania", 1000, "Racing", 1000)), "Racing");
        Candidate c = game(3, "Nuevo", COOP_ONLINE,
                TagVector.fromVotes(Map.of("Metroidvania", 1000, "Souls-like", 900, "Pixel Graphics", 800)), "Action");
        List<Player> group = List.of(player(1, "Gonza", played(racing, 10)), player(2, "Juan", played(hollow, 480)));

        assertThat(favourite(reasons(group, c, CATALOG)))
                .isEqualTo("Tiene lo que más juegan: Metroidvania, como en Hollow Knight, que Juan jugó 480 horas");
    }

    @Test
    void noAnchorWhenThereIsAlreadyASimilarGame() {
        Candidate played = game(1, "Jugado", COOP_ONLINE, TagVector.fromVotes(Map.of("Roguelike", 1000, "Cards", 900)), "Action");
        Candidate c = game(2, "Nuevo", COOP_ONLINE, TagVector.fromVotes(Map.of("Roguelike", 1000, "Cards", 900)), "Action");

        List<String> r = reasons(List.of(player(1, "Gonza", played(played, 50))), c, CATALOG);

        assertThat(r).contains("Parecido a Jugado (50 horas)");
        assertThat(favourite(r)).isEqualTo("Tiene lo que más jugás: Roguelike, Cards");
    }

    /**
     * El caso real: "Supermarket Simulator: Trading, como en Counter-Strike 2". En CS2 "Trading" es un detalle (las
     * skins), pero con el peso por rareza quedaba arriba; el ancla tiene que tener el tag por votos crudos.
     */
    @Test
    void theAnchorGameHasTheTagForReal() {
        OwnedGameStats cs2 = new OwnedGameStats(1, "Counter-Strike 2", java.util.Set.of("Action"),
                new TagVector(Map.of("Trading", 1.0, "FPS", 0.5)), 600 * 60, 0,
                TagVector.fromVotes(Map.of("FPS", 1000, "Trading", 200)));
        OwnedGameStats together = new OwnedGameStats(2, "Super Together", java.util.Set.of("Simulation"),
                TagVector.fromVotes(Map.of("Trading", 1000)), 10 * 60, 0, null);
        Candidate c = game(3, "Supermercado", COOP_ONLINE, TagVector.fromVotes(Map.of("Trading", 1000, "Management", 800)), "Simulation");
        // Los dos se parecen lo mismo al candidato (0,75: alcanza para el ancla, no para "Parecido a").
        GameEmbeddings emb = new GameEmbeddings(Map.of(1L, EmbeddingScoringTest.unit(0.75, 0.66, 0),
                2L, EmbeddingScoringTest.unit(0.75, 0, 0.66), 3L, EmbeddingScoringTest.unit(1, 0, 0)));

        List<String> r = RecommendationEngine.recommend(List.of(player(1, "Gonza", cs2, together)), List.of(c),
                RecommendationFilters.NONE, 1, SocialProof.NONE, emb, EmbeddingTaste::of, CATALOG).get(0).reasons();

        assertThat(favourite(r)).isEqualTo("Tiene lo que más jugás: Trading, como en Super Together (10 horas)");
    }

    /** El caso real: "Warframe: Third Person, Shooter, como en IOSoccer (1.542 horas)". Las horas solas no alcanzan. */
    @Test
    void theAnchorIsTheMostSimilarGameNotTheMostPlayed() {
        Candidate soccer = game(1, "IOSoccer", COOP_ONLINE, TagVector.fromVotes(Map.of("Third Person", 1000, "Football", 1000)), "Sports");
        Candidate gta = game(2, "GTA IV", COOP_ONLINE, TagVector.fromVotes(Map.of("Third Person", 1000, "Open World", 1000)), "Action");
        Candidate c = game(3, "Warframe", COOP_ONLINE, TagVector.fromVotes(Map.of("Third Person", 1000, "Looter", 900, "Space", 900)), "Action");
        Player p = player(1, "Gonza", played(soccer, 1500), played(gta, 55));
        GameEmbeddings close = new GameEmbeddings(Map.of(1L, EmbeddingScoringTest.unit(0, 1, 0),
                2L, EmbeddingScoringTest.unit(0.75, 0, 0.66), 3L, EmbeddingScoringTest.unit(1, 0, 0)));
        GameEmbeddings far = new GameEmbeddings(Map.of(1L, EmbeddingScoringTest.unit(0, 1, 0),
                2L, EmbeddingScoringTest.unit(0.5, 0, 0.87), 3L, EmbeddingScoringTest.unit(1, 0, 0)));

        assertThat(favourite(withEmbeddings(p, c, close))).isEqualTo("Tiene lo que más jugás: Third Person, como en GTA IV (55 horas)");
        // Si ninguno se parece lo suficiente, el motivo va sin juego.
        assertThat(favourite(withEmbeddings(p, c, far))).isEqualTo("Tiene lo que más jugás: Third Person");
    }

    static List<String> withEmbeddings(Player p, Candidate c, GameEmbeddings emb) {
        return RecommendationEngine.recommend(List.of(p), List.of(c), RecommendationFilters.NONE, 1, SocialProof.NONE, emb,
                EmbeddingTaste::of, CATALOG).get(0).reasons();
    }
}
