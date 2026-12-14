package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.Fixtures.SINGLE;
import static com.gonza.quejugamos.recommendation.Fixtures.game;
import static com.gonza.quejugamos.recommendation.Fixtures.played;
import static com.gonza.quejugamos.recommendation.Fixtures.playedRecently;
import static com.gonza.quejugamos.recommendation.Fixtures.tags;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TasteProfileTest {

    @Test
    void theMostPlayedGenreAndTagWeighOne() {
        TasteProfile p = TasteProfile.from(List.of(
                played(game(1, "a", SINGLE, tags("Roguelike"), "RPG"), 100),
                played(game(2, "b", SINGLE, tags("Racing"), "Racing"), 5)));

        assertThat(p.genreWeight("RPG")).isEqualTo(1.0);
        assertThat(p.tagWeight("Roguelike")).isEqualTo(1.0);
        assertThat(p.tagWeight("Racing")).isBetween(0.0, 1.0);
        assertThat(p.tagWeight("Nunca jugado")).isZero();
    }

    @Test
    void hoursCountLogarithmicallySoOneHugeGameDoesNotEraseTheRest() {
        TasteProfile p = TasteProfile.from(List.of(
                played(game(1, "cs", SINGLE, tags("FPS"), "Action"), 650),
                played(game(2, "rpg", SINGLE, tags("JRPG"), "RPG"), 10)));

        assertThat(p.genreWeight("RPG")).isCloseTo(Math.log1p(10) / Math.log1p(650), within(1e-9)).isGreaterThan(0.3);
    }

    @Test
    void aTagCountsMoreTheMoreVotesItHasInTheGame() {
        // En el mismo juego, "Roguelike" es el tag principal y "Pixel Graphics" uno secundario.
        TasteProfile p = TasteProfile.from(List.of(played(game(1, "a", SINGLE, tags("Roguelike", "Bullet Hell", "Pixel Graphics"), "Action"), 50)));

        assertThat(p.tagWeight("Roguelike")).isEqualTo(1.0);
        assertThat(p.tagWeight("Pixel Graphics")).isCloseTo(0.6, within(1e-9));
    }

    @Test
    void recentPlayWeighsMore() {
        TasteProfile p = TasteProfile.from(List.of(
                playedRecently(game(1, "a", SINGLE, tags("Strategy"), "Strategy"), 10),
                played(game(2, "b", SINGLE, tags("Puzzle"), "Puzzle"), 10)));

        assertThat(p.genreWeight("Strategy")).isEqualTo(1.0);
        assertThat(p.genreWeight("Puzzle")).isCloseTo(1 / TasteProfile.RECENT_MULTIPLIER, within(1e-9));
    }

    @Test
    void unplayedGamesDoNotDefineTaste() {
        assertThat(TasteProfile.from(List.of(played(game(1, "regalo", SINGLE, tags("Horror"), "Horror"), 0))).isEmpty()).isTrue();
        assertThat(TasteProfile.from(List.of()).isEmpty()).isTrue();
    }

    @Test
    void softwareInTheLibraryDoesNotShapeThePlayersTaste() {
        // Caso real: horas de Wallpaper Engine no deberian empujar "Casual".
        Candidate wallpaper = game(1, "Wallpaper Engine", SINGLE, tags("Utilities"), "Animation & Modeling", "Casual");
        Candidate shooter = game(2, "CS2", SINGLE, tags("FPS"), "Action");

        Player p = Fixtures.player(1, "Gonza", played(wallpaper, 900), played(shooter, 10));

        assertThat(p.taste().genreWeight("Casual")).isZero();
        assertThat(p.taste().tagWeight("Utilities")).isZero();
        assertThat(p.taste().genreWeight("Action")).isEqualTo(1.0);
        assertThat(p.owns(1)).isTrue();
    }

    @Test
    void topTagsAreOrderedByWeight() {
        TasteProfile p = TasteProfile.from(List.of(
                played(game(1, "a", SINGLE, tags("Roguelike"), "RPG"), 100),
                played(game(2, "b", SINGLE, tags("Survival"), "Action"), 20)));

        assertThat(p.topTags(2)).containsExactly("Roguelike", "Survival");
    }

    @Test
    void tagVectorsKeepOnlyTheTopTagsAndRelativeWeights() {
        Map<String, Integer> votes = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 25; i++) {
            votes.put("tag" + i, 1000 - i);
        }
        TagVector v = TagVector.fromVotes(votes);

        assertThat(v.weights()).hasSize(TagVector.MAX_TAGS);
        assertThat(v.weights().get("tag0")).isEqualTo(1.0);
        assertThat(TagVector.fromVotes(Map.of())).isEqualTo(TagVector.EMPTY);
        assertThat(TagVector.fromVotes(Map.of("x", 0))).isEqualTo(TagVector.EMPTY);
    }

    @Test
    void cosineSimilarity() {
        assertThat(tags("A", "B").cosine(tags("A", "B"))).isCloseTo(1.0, within(1e-9));
        assertThat(tags("A").cosine(tags("Z"))).isZero();
        assertThat(tags("A", "B").cosine(TagVector.EMPTY)).isZero();
        assertThat(tags("A", "B").cosine(tags("B", "C"))).isBetween(0.0, 1.0);
    }
}
