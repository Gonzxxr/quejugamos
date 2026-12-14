package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.Fixtures.COOP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.game;
import static com.gonza.quejugamos.recommendation.Fixtures.played;
import static com.gonza.quejugamos.recommendation.Fixtures.player;
import static com.gonza.quejugamos.recommendation.Fixtures.tags;
import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.recommendation.RecommendationFilters.Mode;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StyleFilterTest {

    static final Candidate ROGUE = game(1, "Roguelike", COOP_ONLINE, tags("Rogue-lite", "Action", "Pixel Graphics"), "Action");
    static final Candidate FARM = game(2, "Granja", COOP_ONLINE, tags("Farming Sim", "Cozy", "Pixel Graphics"), "Simulation");
    static final Candidate SHOOTER = game(3, "Shooter", COOP_ONLINE, tags("FPS", "Action"), "Action");
    /** "Rogue-like" aparece, pero apenas votado: no es de los tags fuertes del juego. */
    static final Candidate BARELY = game(4, "Apenas", COOP_ONLINE,
            TagVector.fromVotes(Map.of("FPS", 1000, "Shooter", 900, "Rogue-like", 50)), "Action");

    static final Player ME = player(1, "Gonza", played(game(100, "Jugado", COOP_ONLINE, tags("Rogue-lite", "FPS", "Farming Sim"), "Action"), 40));

    private static List<String> names(Set<Style> styles) {
        RecommendationFilters f = new RecommendationFilters(Mode.ANY, false, null, false, styles);
        return RecommendationEngine.recommend(List.of(ME), List.of(ROGUE, FARM, SHOOTER, BARELY), f, 10).stream()
                .map(s -> s.game().name()).toList();
    }

    @Test
    void withoutStylesEverythingEnters() {
        assertThat(names(Set.of())).hasSize(4);
    }

    @Test
    void aStyleKeepsOnlyGamesWhereItIsAStrongTag() {
        assertThat(names(Set.of(Style.ROGUELIKE))).containsExactly("Roguelike");
    }

    @Test
    void severalStylesAddUp() {
        assertThat(names(Set.of(Style.ROGUELIKE, Style.FARMING))).containsExactlyInAnyOrder("Roguelike", "Granja");
    }

    @Test
    void theSteamSpellingsAreGroupedUnderOneStyle() {
        assertThat(Style.ROGUELIKE.matches(tags("Rogue-like"))).isTrue();
        assertThat(Style.ROGUELIKE.matches(tags("Action Roguelike"))).isTrue();
        assertThat(Style.FARMING.matches(tags("Farming Sim"))).isTrue();
        assertThat(Style.SHOOTER.matches(tags("Puzzle"))).isFalse();
    }
}
