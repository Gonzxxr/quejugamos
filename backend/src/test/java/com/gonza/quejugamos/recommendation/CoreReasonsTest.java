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
 * Los motivos hablan de lo central del juego (D-41): un tag que en el juego es un detalle no es "lo que más jugás", y
 * "Parecido a" nombra el juego jugado que más se parece entero (embeddings), no el que comparte un tag suelto.
 */
class CoreReasonsTest {

    static ScoredGame only(Player p, Candidate c, GameEmbeddings emb) {
        return RecommendationEngine.recommend(List.of(p), List.of(c), RecommendationFilters.NONE, 1, SocialProof.NONE, emb).get(0);
    }

    /** Un tag con 17% de los votos del principal es un detalle del juego: antes alcanzaba con tenerlo para ser motivo. */
    @Test
    void aTagThatIsADetailInTheGameIsNotAFavouriteReason() {
        Candidate horrorGame = game(1, "Phasmo", COOP_ONLINE, TagVector.fromVotes(Map.of("Horror", 1000, "Investigation", 700)), "Action");
        Candidate poe = game(2, "Action RPG", COOP_ONLINE,
                TagVector.fromVotes(Map.of("Action RPG", 1000, "Hack and Slash", 900, "Loot", 800, "Horror", 170)), "RPG");

        ScoredGame s = only(player(1, "Gonza", played(horrorGame, 200)), poe, GameEmbeddings.NONE);

        assertThat(s.reasons()).noneMatch(r -> r.startsWith("Tiene lo que más jugás"));
    }

    @Test
    void aCentralTagStillCounts() {
        Candidate played = game(1, "Jugado", COOP_ONLINE, TagVector.fromVotes(Map.of("Roguelike", 1000, "Pixel Graphics", 500)), "Action");
        Candidate c = game(2, "Nuevo", COOP_ONLINE, TagVector.fromVotes(Map.of("Deckbuilder", 1000, "Roguelike", 600)), "Strategy");

        ScoredGame s = only(player(1, "Gonza", played(played, 50)), c, GameEmbeddings.NONE);

        assertThat(s.reasons()).contains("Tiene lo que más jugás: Roguelike, como en Jugado (50 horas)");
    }

    /** Lo que decide si un tag es central son los votos crudos, no el peso con rareza (que infla los tags raros). */
    @Test
    void centralityUsesRawVotesNotRarity() {
        Candidate played = game(1, "Jugado", COOP_ONLINE, TagVector.fromVotes(Map.of("Vampires", 1000, "Roguelike", 900)), "Action");
        TagVector raw = TagVector.fromVotes(Map.of("RPG", 1000, "Story Rich", 900, "Vampires", 200));
        // Con rareza, "Vampires" quedo arriba de todo (es rarisimo), pero en el juego es un detalle.
        TagVector weighted = new TagVector(Map.of("Vampires", 1.0, "RPG", 0.3, "Story Rich", 0.4));
        Candidate c = new Candidate(2, "Bloodlines", false, null, null, java.util.Set.of("RPG"), weighted, COOP_ONLINE,
                1000, 0, 20_000L, 9500, 500, null, null, raw);

        ScoredGame s = only(player(1, "Gonza", played(played, 50)), c, GameEmbeddings.NONE);

        assertThat(s.reasons()).noneMatch(r -> r.contains("Vampires"));
    }

    @Test
    void similarGameUsesEmbeddingsWhenThereAreVectors() {
        // Por tags, "Plataformas" se parece mas (comparte todos los tags); por embeddings, "Shooter jugado" es el gemelo.
        Candidate platformer = game(1, "Plataformas", COOP_ONLINE, Fixtures.tags("Action", "Fast-Paced"), "Action");
        Candidate shooter = game(2, "Shooter jugado", COOP_ONLINE, Fixtures.tags("Action", "FPS"), "Action");
        Candidate c = game(3, "Shooter nuevo", COOP_ONLINE, Fixtures.tags("Action", "Fast-Paced"), "Action");
        GameEmbeddings emb = new GameEmbeddings(Map.of(
                1L, EmbeddingScoringTest.unit(0, 1, 0),
                2L, EmbeddingScoringTest.unit(1, 0.05, 0),
                3L, EmbeddingScoringTest.unit(1, 0, 0)));
        Player p = player(1, "Gonza", played(platformer, 100), played(shooter, 10));

        assertThat(only(p, c, emb).reasons()).contains("Parecido a Shooter jugado (10 horas)");
        assertThat(only(p, c, GameEmbeddings.NONE).reasons()).contains("Parecido a Plataformas (100 horas)");
    }

    @Test
    void noSimilarGameWhenNothingIsCloseEnoughByEmbeddings() {
        Candidate farm = game(1, "Granja", COOP_ONLINE, Fixtures.tags("Action", "Fast-Paced"), "Action");
        Candidate c = game(2, "Shooter", COOP_ONLINE, Fixtures.tags("Action", "Fast-Paced"), "Action");
        GameEmbeddings emb = new GameEmbeddings(Map.of(
                1L, EmbeddingScoringTest.unit(0, 1, 0),
                2L, EmbeddingScoringTest.unit(1, 0, 0)));

        assertThat(only(player(1, "Gonza", played(farm, 100)), c, emb).reasons()).noneMatch(r -> r.startsWith("Parecido a"));
    }

    /** Sin vector del candidato (todavia no calculado), se vuelve a comparar por tags como antes. */
    @Test
    void similarGameFallsBackToTagsWithoutTheCandidateVector() {
        Candidate played = game(1, "Jugado", COOP_ONLINE, Fixtures.tags("Roguelike", "Bullet Hell"), "Action");
        Candidate c = game(2, "Nuevo", COOP_ONLINE, Fixtures.tags("Roguelike", "Bullet Hell"), "Action");
        GameEmbeddings emb = new GameEmbeddings(Map.of(1L, EmbeddingScoringTest.unit(1, 0, 0)));

        assertThat(only(player(1, "Gonza", played(played, 30)), c, emb).reasons()).contains("Parecido a Jugado (30 horas)");
    }
}
