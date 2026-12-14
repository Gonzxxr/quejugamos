package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.Fixtures.SINGLE;
import static com.gonza.quejugamos.recommendation.Fixtures.game;
import static com.gonza.quejugamos.recommendation.Fixtures.owned;
import static com.gonza.quejugamos.recommendation.Fixtures.ownedRecently;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;

class TasteProfileTest {

    @Test
    void theMostPlayedGenreWeighsOne() {
        TasteProfile p = TasteProfile.from(List.of(
                owned(game(1, "a", SINGLE, "RPG"), 100), owned(game(2, "b", SINGLE, "Racing"), 5)));

        assertThat(p.weight("RPG")).isEqualTo(1.0);
        assertThat(p.weight("Racing")).isBetween(0.0, 1.0);
        assertThat(p.weight("Nunca jugado")).isZero();
    }

    @Test
    void hoursCountLogarithmicallySoOneHugeGameDoesNotEraseTheRest() {
        // 650 h contra 10 h: con horas lineales seria 65 a 1; con logaritmo, cerca de 2,7 a 1.
        TasteProfile p = TasteProfile.from(List.of(
                owned(game(1, "cs", SINGLE, "Action"), 650), owned(game(2, "rpg", SINGLE, "RPG"), 10)));

        assertThat(p.weight("RPG")).isCloseTo(Math.log1p(10) / Math.log1p(650), within(1e-9)).isGreaterThan(0.3);
    }

    @Test
    void aGenreSharedByManyGamesAccumulates() {
        TasteProfile p = TasteProfile.from(List.of(
                owned(game(1, "a", SINGLE, "Indie"), 10), owned(game(2, "b", SINGLE, "Indie"), 10),
                owned(game(3, "c", SINGLE, "Sports"), 15)));

        assertThat(p.weight("Indie")).isEqualTo(1.0);
        assertThat(p.weight("Sports")).isLessThan(1.0);
    }

    @Test
    void recentPlayWeighsMore() {
        TasteProfile p = TasteProfile.from(List.of(
                ownedRecently(game(1, "a", SINGLE, "Strategy"), 10), owned(game(2, "b", SINGLE, "Puzzle"), 10)));

        assertThat(p.weight("Strategy")).isEqualTo(1.0);
        assertThat(p.weight("Puzzle")).isCloseTo(1 / TasteProfile.RECENT_MULTIPLIER, within(1e-9));
    }

    @Test
    void unplayedGamesDoNotDefineTaste() {
        TasteProfile p = TasteProfile.from(List.of(owned(game(1, "regalo", SINGLE, "Horror"), 0)));

        assertThat(p.isEmpty()).isTrue();
    }

    @Test
    void anEmptyLibraryHasNoTaste() {
        assertThat(TasteProfile.from(List.of()).isEmpty()).isTrue();
        assertThat(TasteProfile.from(List.of()).topGenres(3)).isEmpty();
    }

    @Test
    void softwareInTheLibraryDoesNotShapeThePlayersTaste() {
        // Caso real: horas de Wallpaper Engine (genero "Casual" entre otros) no deberian empujar "Casual".
        Candidate wallpaper = game(1, "Wallpaper Engine", SINGLE, "Animation & Modeling", "Casual");
        Candidate shooter = game(2, "CS2", SINGLE, "Action");

        Player p = Fixtures.player(1, "Gonza", owned(wallpaper, 900), owned(shooter, 10));

        assertThat(p.taste().weight("Casual")).isZero();
        assertThat(p.taste().weight("Action")).isEqualTo(1.0);
        assertThat(p.owns(1)).isTrue();
    }

    @Test
    void topGenresAreOrderedByWeight() {
        TasteProfile p = TasteProfile.from(List.of(
                owned(game(1, "a", SINGLE, "RPG"), 100), owned(game(2, "b", SINGLE, "Action"), 20),
                owned(game(3, "c", SINGLE, "Puzzle"), 1)));

        assertThat(p.topGenres(2)).containsExactly("RPG", "Action");
    }
}
