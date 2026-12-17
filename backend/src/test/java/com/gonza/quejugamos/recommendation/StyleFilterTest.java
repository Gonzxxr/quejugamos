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
        assertThat(Style.ROGUELIKE.matches(tags("Rogue-like"), Set.of())).isTrue();
        assertThat(Style.ROGUELIKE.matches(tags("Action Roguelike"), Set.of())).isTrue();
        assertThat(Style.FARMING.matches(tags("Farming Sim"), Set.of())).isTrue();
        assertThat(Style.SHOOTER.matches(tags("Puzzle"), Set.of())).isFalse();
    }

    @Test
    void incrementalsGroupIdleAndClickerButNotFactoryGames() {
        // Pedido de Gonza: Melvor Idle, Leaf Blower Revolution, Cookie Clicker.
        assertThat(Style.INCREMENTAL.matches(tags("Incremental", "Casual"), Set.of())).isTrue();
        assertThat(Style.INCREMENTAL.matches(tags("Idler", "RPG"), Set.of())).isTrue();
        assertThat(Style.INCREMENTAL.matches(tags("Clicker"), Set.of())).isTrue();
        // Factorio y similares ("Automation") son de construcción, no incrementales.
        assertThat(Style.INCREMENTAL.matches(tags("Automation", "Base-Building"), Set.of())).isFalse();
        assertThat(Style.INCREMENTAL.label()).isEqualTo("Incrementales");
    }

    @Test
    void strategyAlsoNeedsTheSteamGenre() {
        // Persona 5 Royal: "Strategy" bien votado, pero Steam lo pone solo en RPG.
        assertThat(Style.STRATEGY.matches(tags("Strategy", "JRPG"), Set.of("RPG"))).isFalse();
        assertThat(Style.STRATEGY.matches(tags("Strategy", "RTS"), Set.of("Strategy", "Indie"))).isTrue();
        // Con el genero pero sin el tag fuerte tampoco alcanza.
        assertThat(Style.STRATEGY.matches(tags("FPS"), Set.of("Strategy"))).isFalse();
        // Los demas estilos no piden genero.
        assertThat(Style.ROGUELIKE.matches(tags("Rogue-lite"), Set.of())).isTrue();
    }

    @Test
    void theFilterDropsStrategyTaggedGamesWithoutTheGenre() {
        Candidate jrpg = game(5, "JRPG", COOP_ONLINE, tags("Strategy", "JRPG"), "RPG");
        Candidate rts = game(6, "RTS", COOP_ONLINE, tags("RTS", "Strategy"), "Strategy");
        RecommendationFilters f = new RecommendationFilters(Mode.ANY, false, null, false, Set.of(Style.STRATEGY));
        assertThat(RecommendationEngine.recommend(List.of(ME), List.of(jrpg, rts), f, 10).stream()
                .map(s -> s.game().name())).containsExactly("RTS");
    }
}
