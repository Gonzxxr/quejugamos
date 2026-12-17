package com.gonza.quejugamos.recommendation;

import com.gonza.quejugamos.embeddings.GameEmbeddingService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Corre la evaluacion offline contra la base y muestra solo numeros agregados (nada de nombres ni bibliotecas).
 * Se usa con {@code --spring.profiles.active=eval}; no existe en los otros perfiles.
 */
@Component
@Profile("eval")
public class EvaluationRunner implements CommandLineRunner {

    private final RecommendationData data;
    private final JdbcClient jdbc;
    private final GameEmbeddingService embeddingService;

    public EvaluationRunner(RecommendationData data, JdbcClient jdbc, GameEmbeddingService embeddingService) {
        this.data = data;
        this.jdbc = jdbc;
        this.embeddingService = embeddingService;
    }

    /** Las 10 primeras de cada version para las dos personas con mas juegos, para mirar si tienen sentido. */
    private void showSamples(List<Player> players, List<Long> ids, Map<Long, float[]> embeddings) {
        players.stream().sorted(java.util.Comparator.comparingInt((Player p) -> -p.library().size())).limit(2).forEach(p -> {
            List<Candidate> pool = data.loadCandidates(List.of(p.userId()), "AR");
            var filters = RecommendationFilters.NONE;
            var before = RecommendationEngine.recommend(List.of(p), pool, filters, 10);
            var after = RecommendationEngine.recommend(List.of(p), pool, filters, 10, SocialProof.NONE, new GameEmbeddings(embeddings));
            System.out.printf("%n-- Persona %d (%d juegos), top 10 --%n%-38s | %s%n", p.userId(), p.library().size(), "ANTES", "AHORA");
            for (int i = 0; i < 10; i++) {
                System.out.printf("%-38s | %s%n", cut(before.get(i).game().name()), cut(after.get(i).game().name()));
            }
        });
    }

    private static String cut(String s) {
        return s.length() > 36 ? s.substring(0, 35) + "." : s;
    }

    static final double EMB_LO = 0.5;
    static final double EMB_HI = 0.9;

    /** Muestra donde caen las similitudes de embeddings, para elegir EMB_LO y EMB_HI con datos y no a ojo. */
    private static void printSimilarityRange(List<Player> players, List<Candidate> catalog, OfflineEvaluation.Scorer raw) {
        double[] all = players.stream().limit(2).flatMapToDouble(p -> catalog.stream().limit(1500)
                .mapToDouble(c -> raw.score(p, c))).sorted().toArray();
        System.out.printf("Similitud de embeddings (atencion 0.1): p5=%.2f p25=%.2f p50=%.2f p75=%.2f p95=%.2f max=%.2f%n",
                all[all.length / 20], all[all.length / 4], all[all.length / 2], all[all.length * 3 / 4],
                all[all.length * 19 / 20], all[all.length - 1]);
    }

    private static OfflineEvaluation.Weighted w(OfflineEvaluation.Scorer s, double weight) {
        return new OfflineEvaluation.Weighted(s, weight);
    }

    @Override
    public void run(String... args) {
        List<Long> ids = jdbc.sql("""
                SELECT user_id FROM library_entry GROUP BY user_id
                HAVING count(*) FILTER (WHERE playtime_minutes >= :loved) >= 5 ORDER BY user_id
                """).param("loved", OfflineEvaluation.LOVED_MINUTES).query(Long.class).list();
        List<Player> players = data.loadPlayers(ids);
        List<Candidate> catalog = data.loadCatalog("AR");
        System.out.printf("%nEvaluacion offline: %d personas, %d juegos en el catalogo%n", players.size(), catalog.size());

        long start = System.currentTimeMillis();
        int done;
        int total = 0;
        while ((done = embeddingService.refresh(300)) > 0) {
            total += done;
            System.out.printf("  embeddings calculados: %d (%.0f s)%n", total, (System.currentTimeMillis() - start) / 1000.0);
        }
        Map<Long, float[]> embeddings = data.loadEmbeddings().vectors();
        System.out.printf("Embeddings (%s): %d juegos%n", embeddingService.model(), embeddings.size());

        Map<String, OfflineEvaluation.PoolScorer> variants = new LinkedHashMap<>();
        variants.put("calidad sola (referencia)", OfflineEvaluation.PoolScorer.of(OfflineEvaluation.QUALITY_ONLY));
        variants.put("solo generos", OfflineEvaluation.PoolScorer.of(OfflineEvaluation.GENRES_ONLY));
        variants.put("solo tags", OfflineEvaluation.PoolScorer.of(OfflineEvaluation.TAGS_ONLY));
        variants.put("ACTUAL (afinidad + calidad)", OfflineEvaluation.PoolScorer.of(OfflineEvaluation.CURRENT));
        variants.put("embedding: vector promedio", OfflineEvaluation.PoolScorer.of(EmbeddingScorers.meanVector(embeddings)));
        variants.put("embedding: atencion tau=0.2", OfflineEvaluation.PoolScorer.of(EmbeddingScorers.attention(embeddings, 0.2)));
        variants.put("embedding: atencion tau=0.1", OfflineEvaluation.PoolScorer.of(EmbeddingScorers.attention(embeddings, 0.1)));
        variants.put("embedding: atencion tau=0.05", OfflineEvaluation.PoolScorer.of(EmbeddingScorers.attention(embeddings, 0.05)));

        var tags = OfflineEvaluation.TAGS_ONLY;
        var quality = OfflineEvaluation.QUALITY_ONLY;
        var raw = EmbeddingScorers.attention(embeddings, 0.1);
        printSimilarityRange(players, catalog, raw);
        var emb = EmbeddingScorers.calibrated(raw, EMB_LO, EMB_HI);
        var pop = OfflineEvaluation.POPULARITY_01;
        variants.clear();
        variants.put("ACTUAL antes (afinidad + calidad)", OfflineEvaluation.PoolScorer.of(OfflineEvaluation.CURRENT));
        variants.put("popularidad sola (referencia)", OfflineEvaluation.PoolScorer.of(pop));
        variants.put("gusto: tags", OfflineEvaluation.PoolScorer.of(tags));
        variants.put("gusto: embeddings", OfflineEvaluation.PoolScorer.of(emb));
        variants.put("NUEVO (motor con embeddings)", OfflineEvaluation.PoolScorer.of(
                OfflineEvaluation.production(new GameEmbeddings(embeddings))));

        showSamples(players, ids, embeddings);

        for (Double band : new Double[] {null, 0.7}) {
            System.out.printf("%n%s%n", band == null
                    ? "== CONTRA TODO EL CATALOGO (la popularidad ayuda) =="
                    : "== CONTRA JUEGOS DE POPULARIDAD PARECIDA (solo el gusto acierta; al azar = 50%) ==");
            System.out.printf("%-34s %5s %7s %7s %6s %9s %8s%n", "variante", "casos", "top10", "top50", "MRR", "percentil", "mediana");
            for (var e : variants.entrySet()) {
                var r = OfflineEvaluation.evaluatePool(players, catalog, e.getValue(), band);
                System.out.printf("%-34s %5d %6.1f%% %6.1f%% %6.3f %6.1f+-%.1f %8.0f%n", e.getKey(), r.cases(),
                        100 * r.hitAt10(), 100 * r.hitAt50(), r.mrr(), 100 * r.percentile(), 100 * r.percentileStdErr(), r.medianRank());
            }
        }
    }
}
