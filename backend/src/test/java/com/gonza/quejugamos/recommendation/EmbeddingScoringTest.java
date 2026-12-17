package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.Fixtures.COOP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.game;
import static com.gonza.quejugamos.recommendation.Fixtures.played;
import static com.gonza.quejugamos.recommendation.Fixtures.player;
import static com.gonza.quejugamos.recommendation.Fixtures.reviews;
import static com.gonza.quejugamos.recommendation.Fixtures.tags;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** El puntaje con embeddings (D-29), con vectores de 3 numeros armados a mano: cada eje es "un tipo de juego". */
class EmbeddingScoringTest {

    static final float[] SHOOTER = unit(1, 0, 0);
    static final float[] FARM = unit(0, 1, 0);
    static final float[] PUZZLE = unit(0, 0, 1);

    static float[] unit(double x, double y, double z) {
        double n = Math.sqrt(x * x + y * y + z * z);
        return new float[] {(float) (x / n), (float) (y / n), (float) (z / n)};
    }

    static Candidate g(long id, String name, String... tagNames) {
        return game(id, name, COOP_ONLINE, tags(tagNames), "Action");
    }

    static GameEmbeddings vectors(Object... idsAndVectors) {
        Map<Long, float[]> m = new HashMap<>();
        for (int i = 0; i < idsAndVectors.length; i += 2) {
            m.put(((Number) idsAndVectors[i]).longValue(), (float[]) idsAndVectors[i + 1]);
        }
        return new GameEmbeddings(m);
    }

    // Lo que Gonza juega: un shooter y un juego de granjas, los dos mucho.
    static final Candidate CS = g(1, "Shooter", "FPS");
    static final Candidate STARDEW = g(2, "Granja", "Farming");

    static final Player GONZA = player(1, "Gonza", played(CS, 300), played(STARDEW, 300));

    @Test
    void aGameCloseToWhatIPlayFitsMoreThanAnUnrelatedOne() {
        GameEmbeddings emb = vectors(1, SHOOTER, 2, FARM, 10, unit(1, 0.2, 0), 11, PUZZLE);
        EmbeddingTaste taste = EmbeddingTaste.of(GONZA, emb);

        assertThat(taste.affinity(emb.get(10))).isGreaterThan(0.9);
        assertThat(taste.affinity(emb.get(11))).isLessThan(0.1);
    }

    @Test
    void aPersonWhoPlaysDifferentThingsIsNotAveragedIntoTheMiddle() {
        // Con un promedio, un juego de granjas quedaria a medio camino entre shooter y granja. Con atencion se mide
        // contra sus juegos de granjas.
        GameEmbeddings emb = vectors(1, SHOOTER, 2, FARM, 10, FARM);
        EmbeddingTaste taste = EmbeddingTaste.of(GONZA, emb);

        assertThat(taste.affinity(emb.get(10))).isGreaterThan(0.85);
    }

    @Test
    void softwareDoesNotCountAsTaste() {
        Candidate wallpaper = game(3, "Wallpaper Engine", COOP_ONLINE, tags(), "Utilities");
        Player p = player(1, "Gonza", played(wallpaper, 900));

        assertThat(EmbeddingTaste.of(p, vectors(3, PUZZLE)).isEmpty()).isTrue();
    }

    @Test
    void embeddingsFindAGameTheTagsMissWhenItSharesNoTagWithMyLibrary() {
        // Los tags no se parecen en nada (el juego nuevo dice "Cozy"), pero el modelo lo ubica junto a la granja.
        Candidate cozy = g(10, "Granja nueva", "Cozy");
        Candidate puzzle = g(11, "Puzzle", "Puzzle");
        GameEmbeddings emb = vectors(1, SHOOTER, 2, FARM, 10, unit(0.1, 1, 0), 11, PUZZLE);

        List<ScoredGame> picks = RecommendationEngine.recommend(List.of(GONZA), List.of(puzzle, cozy),
                RecommendationFilters.NONE, 2, SocialProof.NONE, emb);

        assertThat(picks.get(0).game().name()).isEqualTo("Granja nueva");
        assertThat(picks.get(0).score()).isGreaterThan(picks.get(1).score());
    }

    @Test
    void popularityBreaksATieBetweenGamesThatFitEqually() {
        Candidate famous = reviews(g(10, "Famoso", "Farming"), 190_000, 10_000);
        Candidate unknown = reviews(g(11, "Desconocido", "Farming"), 900, 100);
        GameEmbeddings emb = vectors(1, SHOOTER, 2, FARM, 10, FARM, 11, FARM);

        List<ScoredGame> picks = RecommendationEngine.recommend(List.of(GONZA), List.of(unknown, famous),
                RecommendationFilters.NONE, 2, SocialProof.NONE, emb);

        assertThat(picks.get(0).game().name()).isEqualTo("Famoso");
    }

    @Test
    void popularityCannotRescueAGameThatDoesNotFit() {
        Candidate famousButOff = reviews(g(10, "Famoso pero no", "Puzzle"), 290_000, 10_000);
        Candidate fits = reviews(g(11, "Chico pero si", "Farming"), 900, 100);
        GameEmbeddings emb = vectors(1, SHOOTER, 2, FARM, 10, PUZZLE, 11, FARM);

        List<ScoredGame> picks = RecommendationEngine.recommend(List.of(GONZA), List.of(famousButOff, fits),
                RecommendationFilters.NONE, 2, SocialProof.NONE, emb);

        assertThat(picks.get(0).game().name()).isEqualTo("Chico pero si");
    }

    @Test
    void withoutEmbeddingsTheScoreIsTheOldOne() {
        Candidate c = g(10, "Otro", "FPS");

        ScoredGame now = RecommendationEngine.score(List.of(GONZA), c);
        double old = RecommendationEngine.AFFINITY_SHARE * RecommendationEngine.affinity(GONZA, c)
                + RecommendationEngine.QUALITY_SHARE * c.quality();

        assertThat(now.score()).isCloseTo(old, within(1e-12));
    }

    @Test
    void theEvaluationScorerIsTheEngineScore() {
        Candidate c = g(10, "Otro", "FPS", "Farming");
        GameEmbeddings emb = vectors(1, SHOOTER, 2, FARM, 10, unit(1, 1, 0));

        double engine = RecommendationEngine.score(List.of(GONZA), c, SocialProof.NONE,
                RecommendationEngine.Scoring.of(List.of(GONZA), emb)).score();

        assertThat(OfflineEvaluation.production(emb).score(GONZA, c)).isCloseTo(engine, within(1e-12));
    }

    @Test
    void aGroupIsLimitedByWhoLikesItLeast() {
        Candidate farm = g(10, "Granja", "Farming");
        Player shooterFan = player(2, "Shooter", played(CS, 300));
        GameEmbeddings emb = vectors(1, SHOOTER, 2, FARM, 10, FARM);

        ScoredGame forGroup = RecommendationEngine.score(List.of(GONZA, shooterFan), farm, SocialProof.NONE,
                RecommendationEngine.Scoring.of(List.of(GONZA, shooterFan), emb));

        assertThat(forGroup.playerScores().get(2L)).isLessThan(forGroup.playerScores().get(1L));
        assertThat(forGroup.playerScores().get(2L)).isLessThan(0.2);
    }
}
