package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.Fixtures.COOP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.SINGLE;
import static com.gonza.quejugamos.recommendation.Fixtures.game;
import static com.gonza.quejugamos.recommendation.Fixtures.played;
import static com.gonza.quejugamos.recommendation.Fixtures.player;
import static com.gonza.quejugamos.recommendation.Fixtures.reviews;
import static com.gonza.quejugamos.recommendation.Fixtures.tags;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class OfflineEvaluationTest {

    static final Candidate R1 = game(1, "Roguelike 1", COOP_ONLINE, tags("Roguelike", "Bullet Hell", "Pixel Graphics"), "Action");
    static final Candidate R2 = game(2, "Roguelike 2", COOP_ONLINE, tags("Roguelike", "Bullet Hell", "Arena Shooter"), "Action");
    static final Candidate R3 = game(3, "Roguelike 3", COOP_ONLINE, tags("Roguelike", "Deckbuilder", "Pixel Graphics"), "Action");
    static final Candidate R4 = game(4, "Roguelike 4", COOP_ONLINE, tags("Roguelike", "Bullet Hell"), "Action");

    /** Cinco juegos de deportes, todos mejor valorados que los roguelikes, para que la calidad sola no sirva. */
    static List<Candidate> sports() {
        List<Candidate> out = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            out.add(reviews(game(100 + i, "Deporte " + i, SINGLE, tags("Sports", "Management"), "Sports"), 99_000, 1_000));
        }
        return out;
    }

    static List<Candidate> catalog(Candidate... extra) {
        List<Candidate> all = new ArrayList<>(sports());
        all.addAll(List.of(extra));
        return all;
    }

    // Quien juega roguelikes; R4 es el que se le saca y tiene que reencontrar.
    static final Player FAN = player(1, "Fan", played(R1, 40), played(R2, 30), played(R3, 20), played(R4, 15));

    @Test
    void aScorerThatUnderstandsTasteFindsTheHeldOutGameFirst() {
        var result = OfflineEvaluation.evaluate(List.of(FAN), catalog(R1, R2, R3, R4), OfflineEvaluation.TAGS_ONLY);

        assertThat(result.cases()).isEqualTo(4);
        assertThat(result.hitAt10()).isEqualTo(1.0);
        assertThat(result.percentile()).isGreaterThan(0.99);
    }

    @Test
    void theBaselineWithoutTasteDoesWorse() {
        // La calidad pone a los juegos de deportes (mas valorados) delante de cualquier roguelike.
        var quality = OfflineEvaluation.evaluate(List.of(FAN), catalog(R1, R2, R3, R4), OfflineEvaluation.QUALITY_ONLY);
        var taste = OfflineEvaluation.evaluate(List.of(FAN), catalog(R1, R2, R3, R4), OfflineEvaluation.TAGS_ONLY);

        assertThat(quality.percentile()).isLessThan(taste.percentile());
        assertThat(quality.mrr()).isLessThan(taste.mrr());
    }

    @Test
    void aTieCountsAsBeingBehind() {
        // Un puntaje que da lo mismo a todos no puede quedar primero por suerte.
        var result = OfflineEvaluation.evaluate(List.of(FAN), catalog(R1, R2, R3, R4), (p, c) -> 1.0);

        // Compite contra los 5 de deportes y queda sexto: el ultimo, aunque todos valgan lo mismo.
        assertThat(result.medianRank()).isEqualTo(6.0);
        assertThat(result.percentile()).isZero();
    }

    @Test
    void gamesTheProductWouldNeverRecommendAreSkippedNotCounted() {
        // R4 con 10 resenas: nadie lo recomendaria a quien no lo tiene, asi que no es un caso valido.
        Candidate obscure = reviews(R4, 9, 1);
        var result = OfflineEvaluation.evaluate(List.of(FAN), catalog(R1, R2, R3, obscure), OfflineEvaluation.TAGS_ONLY);

        assertThat(result.cases()).isEqualTo(3);
        assertThat(result.skipped()).isEqualTo(1);
    }

    @Test
    void lightlyPlayedGamesAreNotUsedAsCases() {
        Player casual = player(2, "Casual", played(R1, 40), played(R2, 30), OwnedGame.minutes(R3, 90));

        var result = OfflineEvaluation.evaluate(List.of(casual), catalog(R1, R2, R3), OfflineEvaluation.TAGS_ONLY);

        assertThat(result.cases()).isEqualTo(2);
    }

    @Test
    void currentScorerMatchesWhatTheEngineDoesForOnePerson() {
        Player without = player(1, "Fan", played(R1, 40), played(R2, 30));
        Candidate c = game(9, "Otro", COOP_ONLINE, tags("Roguelike", "Deckbuilder"), "Action");

        double expected = RecommendationEngine.score(List.of(without), c).score();

        assertThat(OfflineEvaluation.CURRENT.score(without, c)).isEqualTo(expected);
    }

    /** Atajo local para un juego con pocos minutos. */
    private static final class OwnedGame {
        static OwnedGameStats minutes(Candidate c, int minutes) {
            return Fixtures.playedMinutes(c, minutes);
        }
    }
}
