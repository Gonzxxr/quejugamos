package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.Fixtures.COOP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.game;
import static com.gonza.quejugamos.recommendation.Fixtures.played;
import static com.gonza.quejugamos.recommendation.Fixtures.player;
import static com.gonza.quejugamos.recommendation.Fixtures.tags;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Empuje colaborativo (D-20): si a varias personas con gustos parecidos les encanto un juego (lo eligieron y lo
 * jugaron mas de 2 horas), sube un poco para quien tiene esos gustos.
 */
class SocialProofTest {

    static final Candidate ROGUE = game(100, "Roguelike jugado", COOP_ONLINE, tags("Roguelike", "Bullet Hell", "Pixel Graphics"), "Action");
    static final Candidate SPORTS = game(101, "Deportes jugado", COOP_ONLINE, tags("Sports", "Football", "Management"), "Sports");

    // Dos candidatos iguales en todo; el que tenga evidencia social tiene que ganar.
    static final Candidate A = game(1, "Juego A", COOP_ONLINE, tags("Roguelike", "Bullet Hell"), "Action");
    static final Candidate B = game(2, "Juego B", COOP_ONLINE, tags("Roguelike", "Bullet Hell"), "Action");

    static final Player GONZA = player(1, "Gonza", played(ROGUE, 50));

    /** Gustos parecidos a Gonza (roguelikes) o distintos (deportes). */
    private static TasteProfile alike() {
        return player(50, "x", played(ROGUE, 30)).taste();
    }

    private static TasteProfile different() {
        return player(51, "y", played(SPORTS, 30)).taste();
    }

    private static SocialProof proof(long gameId, TasteProfile... people) {
        java.util.List<SocialProof.Success> list = new java.util.ArrayList<>();
        for (int i = 0; i < people.length; i++) {
            list.add(new SocialProof.Success(1000L + i, people[i]));
        }
        return new SocialProof(Map.of(gameId, list), SocialProof.Settings.DEFAULT);
    }

    private static List<ScoredGame> solo(SocialProof proof, Candidate... candidates) {
        return RecommendationEngine.recommend(List.of(GONZA), List.of(candidates), RecommendationFilters.NONE, candidates.length, proof);
    }

    @Test
    void threeAlikePeopleWhoLovedItPushItUpAndSaySoWithoutNames() {
        List<ScoredGame> result = solo(proof(2, alike(), alike(), alike()), A, B);

        assertThat(result.get(0).game().name()).isEqualTo("Juego B");
        assertThat(result.get(0).reasons()).contains("A 3 jugadores con gustos parecidos a los tuyos les encantó");
    }

    @Test
    void withFewerThanTheMinimumNothingChanges() {
        List<ScoredGame> result = solo(proof(2, alike(), alike()), A, B);

        assertThat(result.get(0).game().name()).isEqualTo("Juego A");
        assertThat(result).allSatisfy(s -> assertThat(s.reasons()).noneMatch(r -> r.contains("gustos parecidos")));
    }

    @Test
    void peopleWithDifferentTastesDoNotCount() {
        List<ScoredGame> result = solo(proof(2, different(), different(), different(), alike()), A, B);

        assertThat(result.get(0).game().name()).isEqualTo("Juego A");
    }

    @Test
    void thePushIsCappedSoAGameThatIsNotForYouDoesNotJumpAhead() {
        Candidate notForMe = game(3, "Deportes nuevo", COOP_ONLINE, tags("Sports", "Football"), "Sports");
        // Diez personas parecidas a Gonza lo amaron (raro, pero posible): igual no le gana a un roguelike.
        TasteProfile[] crowd = new TasteProfile[10];
        java.util.Arrays.fill(crowd, alike());

        List<ScoredGame> result = solo(proof(3, crowd), notForMe, A);

        assertThat(result.get(0).game().name()).isEqualTo("Juego A");
        ScoredGame sports = result.stream().filter(s -> s.game().gameId() == 3).findFirst().orElseThrow();
        ScoredGame base = RecommendationEngine.recommend(List.of(GONZA), List.of(notForMe), RecommendationFilters.NONE, 1).get(0);
        assertThat(sports.score() - base.score()).isLessThanOrEqualTo(SocialProof.Settings.DEFAULT.maxBoost() + 1e-9);
    }

    @Test
    void inAGroupTheReasonTalksToEveryone() {
        Player juan = player(2, "Juan", played(ROGUE, 20));

        ScoredGame s = RecommendationEngine.recommend(List.of(GONZA, juan), List.of(B), RecommendationFilters.NONE, 1,
                proof(2, alike(), alike(), alike(), alike())).get(0);

        assertThat(s.reasons()).contains("A 4 jugadores con gustos parecidos a los de ustedes les encantó");
    }

    @Test
    void theGroupMembersThemselvesAreNotTheirOwnEvidence() {
        Player juan = player(2, "Juan", played(ROGUE, 20));
        SocialProof proof = new SocialProof(Map.of(2L, List.of(
                new SocialProof.Success(1L, alike()), new SocialProof.Success(2L, alike()), new SocialProof.Success(1000L, alike()))),
                SocialProof.Settings.DEFAULT);

        ScoredGame s = RecommendationEngine.recommend(List.of(GONZA, juan), List.of(B), RecommendationFilters.NONE, 1, proof).get(0);

        assertThat(s.reasons()).noneMatch(r -> r.contains("gustos parecidos"));
    }

    @Test
    void theMinimumIsConfigurable() {
        SocialProof two = new SocialProof(Map.of(2L, List.of(new SocialProof.Success(1000L, alike()), new SocialProof.Success(1001L, alike()))),
                new SocialProof.Settings(2, 0.5, 0.1));

        assertThat(solo(two, A, B).get(0).game().name()).isEqualTo("Juego B");
    }
}
