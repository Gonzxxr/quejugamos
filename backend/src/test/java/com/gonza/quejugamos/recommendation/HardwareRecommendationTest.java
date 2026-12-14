package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.Fixtures.COOP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.game;
import static com.gonza.quejugamos.recommendation.Fixtures.needs;
import static com.gonza.quejugamos.recommendation.Fixtures.played;
import static com.gonza.quejugamos.recommendation.Fixtures.player;
import static com.gonza.quejugamos.recommendation.Fixtures.tags;
import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.recommendation.HardwareFit.Fit;
import com.gonza.quejugamos.recommendation.RecommendationFilters.Mode;
import java.util.List;
import org.junit.jupiter.api.Test;

/** El filtro de hardware en el motor: se muestra con aviso (decision de Gonza) y el interruptor lo saca (D-17). */
class HardwareRecommendationTest {

    static final Candidate VAMPIRE = game(100, "Vampire Survivors", COOP_ONLINE, tags("Roguelike", "Bullet Hell"), "Action");
    static final Hardware GAMER = new Hardware(10, "RTX 3060", 8, 16384);
    static final Hardware OLD_PC = new Hardware(6, "GTX 960", 4, 8192);

    static final Candidate LIGHT = needs(game(1, "Liviano", COOP_ONLINE, tags("Roguelike"), "Action"),
            new MinSpecs(6, "GTX 960", false, 4, 4096));
    static final Candidate HEAVY = needs(game(2, "Pesado", COOP_ONLINE, tags("Roguelike"), "Action"),
            new MinSpecs(9, "RTX 2060", false, 5, 8192));
    static final Candidate TIGHT = needs(game(3, "Justo", COOP_ONLINE, tags("Roguelike"), "Action"),
            new MinSpecs(7, "GTX 1650", false, 4, 8192));

    private static Player me(Hardware hw) {
        return player(1, "Gonza", played(VAMPIRE, 50)).withHardware(hw);
    }

    private static ScoredGame only(List<Player> players, Candidate c) {
        return RecommendationEngine.recommend(players, List.of(c), RecommendationFilters.NONE, 1).get(0);
    }

    @Test
    void saysItRunsAndWhy() {
        ScoredGame s = only(List.of(me(GAMER)), LIGHT);

        assertThat(s.fits().get(1L).fit()).isEqualTo(Fit.RUNS);
        assertThat(s.reasons()).contains("Corre en tu PC (pide GTX 960 y tenés RTX 3060)");
    }

    @Test
    void whatDoesNotRunIsShownWithAWarningNotHidden() {
        ScoredGame s = only(List.of(me(OLD_PC)), HEAVY);

        assertThat(s.fits().get(1L).fit()).isEqualTo(Fit.NO);
        assertThat(s.reasons()).contains("Tu PC no llega: pide RTX 2060 y tenés GTX 960");
    }

    @Test
    void oneLevelBelowMayRunTight() {
        assertThat(only(List.of(me(OLD_PC)), TIGHT).reasons()).contains("Puede andar justo en tu PC: pide GTX 1650 y tenés GTX 960");
    }

    @Test
    void ramAndCpuAreExplainedInTheirOwnWords() {
        Candidate ramHungry = needs(game(4, "Mucha RAM", COOP_ONLINE, tags("Roguelike"), "Action"), new MinSpecs(6, "GTX 960", false, 4, 16384));
        Candidate cpuHungry = needs(game(5, "Mucho CPU", COOP_ONLINE, tags("Roguelike"), "Action"), new MinSpecs(6, "GTX 960", false, 6, null));

        assertThat(only(List.of(me(OLD_PC)), ramHungry).reasons()).contains("Tu PC no llega: pide 16 GB de RAM y tenés 8 GB");
        assertThat(only(List.of(me(OLD_PC)), cpuHungry).reasons()).contains("Puede andar justo en tu PC: el procesador está por debajo de lo que pide");
    }

    @Test
    void withoutThePcThereIsNoHardwareReason() {
        ScoredGame s = only(List.of(player(1, "Gonza", played(VAMPIRE, 50))), HEAVY);

        assertThat(s.fits().get(1L).fit()).isEqualTo(Fit.UNKNOWN);
        assertThat(s.reasons()).noneMatch(r -> r.contains("PC"));
    }

    @Test
    void runsOnlyLeavesOutWhatDoesNotReachButKeepsWhatIsTight() {
        RecommendationFilters runsOnly = new RecommendationFilters(Mode.ANY, false, null, true);

        List<ScoredGame> result = RecommendationEngine.recommend(List.of(me(OLD_PC)), List.of(LIGHT, HEAVY, TIGHT), runsOnly, 3);

        assertThat(result).extracting(s -> s.game().name()).containsExactlyInAnyOrder("Liviano", "Justo");
    }

    @Test
    void runsOnlyKeepsGamesWhoseRequirementsWeDoNotKnow() {
        Candidate unknown = game(6, "Sin requisitos", COOP_ONLINE, tags("Roguelike"), "Action");
        RecommendationFilters runsOnly = new RecommendationFilters(Mode.ANY, false, null, true);

        assertThat(RecommendationEngine.recommend(List.of(me(OLD_PC)), List.of(unknown), runsOnly, 1)).hasSize(1);
    }

    // --- grupo ---

    private static Player juan(Hardware hw) {
        return player(2, "Juan", played(VAMPIRE, 20)).withHardware(hw);
    }

    @Test
    void inAGroupItSaysWhenItRunsOnEveryonesPc() {
        assertThat(only(List.of(me(GAMER), juan(GAMER)), LIGHT).reasons()).contains("Corre en las PCs de todos");
    }

    @Test
    void inAGroupItNamesWhosePcIsShort() {
        assertThat(only(List.of(me(GAMER), juan(OLD_PC)), TIGHT).reasons()).contains("En la PC de Juan puede andar justo");
        assertThat(only(List.of(me(GAMER), juan(OLD_PC)), HEAVY).reasons()).contains("La PC de Juan no llega (pide RTX 2060)");
    }

    @Test
    void inAGroupRunsOnlyLeavesOutWhatSomeoneCannotRun() {
        RecommendationFilters runsOnly = new RecommendationFilters(Mode.ANY, false, null, true);

        List<ScoredGame> result = RecommendationEngine.recommend(List.of(me(GAMER), juan(OLD_PC)), List.of(LIGHT, HEAVY), runsOnly, 3);

        assertThat(result).extracting(s -> s.game().name()).containsExactly("Liviano");
    }

    @Test
    void inAGroupMembersWithoutAPcAreLeftOutOfTheReason() {
        Player pedro = player(3, "Pedro", played(VAMPIRE, 10));

        assertThat(only(List.of(me(GAMER), juan(GAMER), pedro), LIGHT).reasons()).contains("Corre en las PCs de Gonza y Juan");
    }
}
