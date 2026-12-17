package com.gonza.quejugamos.recommendation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Mide que tan bien recomienda un puntaje, sin usuarios nuevos: para cada juego que alguien jugo mucho, se lo saca de su
 * biblioteca, se rearma su gusto sin el, y se ve en que lugar queda ese juego entre todos los candidatos. Si el puntaje
 * entiende el gusto de la persona, el juego que de verdad le encanto tiene que quedar arriba.
 *
 * <p>Es codigo puro (no toca la base) para poder probarlo con casos armados a mano. Sirve para decidir con numeros si un
 * cambio mejora o empeora, en vez de mirar resultados sueltos.
 *
 * <p>Que se mide, y sus limites:
 * <ul>
 *   <li>El juego sacado compite contra el catalogo entero que esa persona no jugo mas de 2 horas, con las mismas
 *       condiciones que el producto: jugable, y con reseñas suficientes si nadie lo tiene (D-12). El precio no entra:
 *       no es una cuestion de gusto.</li>
 *   <li>Los juegos que no pasan esas condiciones no se pueden recomendar nunca, asi que se cuentan aparte
 *       ({@link Result#skipped()}) y no suman ni restan.</li>
 *   <li>Un empate cuenta como estar detras: un puntaje que no distingue entre dos juegos no puede llevarse el credito
 *       de haber puesto primero al que importaba.</li>
 *   <li>Con pocas personas, los numeros son ruidosos: sirven para comparar variantes sobre los mismos datos, no como
 *       un valor absoluto.</li>
 * </ul>
 */
public final class OfflineEvaluation {

    /** Desde cuantos minutos jugados un juego cuenta como "le encanto". 10 horas. */
    public static final int LOVED_MINUTES = 600;

    private OfflineEvaluation() {
    }

    /** Puntaje de un candidato para un jugador: mas alto, mas recomendable. */
    @FunctionalInterface
    public interface Scorer {
        double score(Player player, Candidate candidate);
    }

    /**
     * Puntua a todos los candidatos de una persona juntos. Hace falta para combinar puntajes de escalas distintas
     * (tags, embeddings, calidad): cada uno se estandariza contra el resto de los candidatos de esa persona.
     */
    @FunctionalInterface
    public interface PoolScorer {
        double[] score(Player player, List<Candidate> pool);

        static PoolScorer of(Scorer scorer) {
            return (p, pool) -> pool.stream().mapToDouble(c -> scorer.score(p, c)).toArray();
        }
    }

    /** Un puntaje y cuanto pesa en una combinacion. */
    public record Weighted(Scorer scorer, double weight) {
    }

    /**
     * Combina puntajes: a cada uno lo pasa a "cuantos desvios esta por encima del promedio de los candidatos de esa
     * persona" y suma los resultados ponderados. Asi un puntaje que va de 0,5 a 0,9 y otro que va de 0 a 0,3 pesan lo
     * que dice el peso, no lo que dice su escala.
     */
    public static PoolScorer blend(List<Weighted> parts) {
        return (p, pool) -> {
            double[] total = new double[pool.size()];
            for (Weighted part : parts) {
                double[] raw = pool.stream().mapToDouble(c -> part.scorer().score(p, c)).toArray();
                double mean = java.util.Arrays.stream(raw).average().orElse(0);
                double variance = java.util.Arrays.stream(raw).map(x -> (x - mean) * (x - mean)).average().orElse(0);
                double std = Math.sqrt(variance);
                for (int i = 0; i < raw.length; i++) {
                    total[i] += part.weight() * (std == 0 ? 0 : (raw[i] - mean) / std);
                }
            }
            return total;
        };
    }

    /**
     * @param cases     juegos sacados y evaluados
     * @param skipped   juegos queridos que el producto nunca recomendaria (sin reseñas suficientes, no jugables...)
     * @param hitAt10   fraccion de casos donde el juego quedo entre los 10 primeros
     * @param hitAt50   fraccion donde quedo entre los 50 primeros
     * @param mrr       promedio de 1 / posicion (premia mucho quedar primero)
     * @param percentile promedio de que tan arriba quedo, de 0 (ultimo) a 1 (primero); al azar da 0,5
     * @param percentileStdErr error estandar del percentil: dos variantes que difieren menos que esto no se distinguen
     * @param medianRank mediana de la posicion
     * @param pool      promedio de candidatos contra los que competia cada juego
     */
    public record Result(int cases, int skipped, double hitAt10, double hitAt50, double mrr, double percentile,
            double medianRank, double pool, double percentileStdErr) {
    }

    /**
     * @param players  quienes se evaluan, con toda su biblioteca
     * @param catalog  todos los juegos que existen para recomendar (incluidos los que cada uno ya tiene)
     */
    public static Result evaluate(List<Player> players, List<Candidate> catalog, Scorer scorer) {
        return evaluatePool(players, catalog, PoolScorer.of(scorer));
    }

    public static Result evaluatePool(List<Player> players, List<Candidate> catalog, PoolScorer scorer) {
        return evaluatePool(players, catalog, scorer, null);
    }

    /**
     * @param popularityBand si no es null, cada juego compite solo contra candidatos de popularidad parecida (la
     *                       diferencia de {@code ln(1 + reseñas)} no pasa de este valor). La gente compra y juega lo
     *                       conocido, asi que sin esto cualquier puntaje que prefiera lo popular parece genial aunque
     *                       no entienda el gusto de nadie; con esto, solo el gusto puede acertar.
     */
    public static Result evaluatePool(List<Player> players, List<Candidate> catalog, PoolScorer scorer, Double popularityBand) {
        Map<Long, Candidate> byId = new HashMap<>();
        catalog.forEach(c -> byId.put(c.gameId(), c));

        List<Integer> ranks = new ArrayList<>();
        double poolSum = 0;
        double percentileSum = 0;
        List<Double> percentiles = new ArrayList<>();
        int skipped = 0;
        for (Player player : players) {
            for (OwnedGameStats loved : player.library().values()) {
                if (loved.minutes() < LOVED_MINUTES) {
                    continue;
                }
                Candidate target = byId.get(loved.gameId());
                if (target == null || !recommendable(target)) {
                    skipped++;
                    continue;
                }
                Map<Long, OwnedGameStats> rest = new HashMap<>(player.library());
                rest.remove(loved.gameId());
                Player without = Player.of(player.userId(), player.displayName(), rest);
                if (without.taste().isEmpty()) {
                    skipped++;
                    continue;
                }

                List<Candidate> pool = new ArrayList<>();
                pool.add(target);
                for (Candidate c : catalog) {
                    if (c.gameId() == target.gameId()) {
                        continue;
                    }
                    OwnedGameStats own = without.library().get(c.gameId());
                    if ((own != null && own.minutes() > RecommendationEngine.NEW_GAME_MAX_MINUTES) || !recommendable(c)) {
                        continue;
                    }
                    if (popularityBand != null && Math.abs(Math.log1p(c.totalReviews()) - Math.log1p(target.totalReviews())) > popularityBand) {
                        continue;
                    }
                    pool.add(c);
                }
                double[] scores = scorer.score(without, pool);
                int ahead = 0;
                for (int i = 1; i < scores.length; i++) {
                    if (scores[i] >= scores[0]) {
                        ahead++;
                    }
                }
                int poolSize = pool.size() - 1;
                int rank = ahead + 1;
                ranks.add(rank);
                poolSum += poolSize + 1;
                double pct = poolSize == 0 ? 1 : 1.0 - (double) ahead / poolSize;
                percentileSum += pct;
                percentiles.add(pct);
            }
        }
        int n = ranks.size();
        if (n == 0) {
            return new Result(0, skipped, 0, 0, 0, 0, 0, 0, 0);
        }
        List<Integer> sorted = ranks.stream().sorted().toList();
        double median = n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
        return new Result(n, skipped,
                ranks.stream().filter(r -> r <= 10).count() / (double) n,
                ranks.stream().filter(r -> r <= 50).count() / (double) n,
                ranks.stream().mapToDouble(r -> 1.0 / r).average().orElse(0),
                percentileSum / n, median, poolSum / n, stdErr(percentiles));
    }

    private static double stdErr(List<Double> values) {
        int n = values.size();
        if (n < 2) {
            return 0;
        }
        double mean = values.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double variance = values.stream().mapToDouble(v -> (v - mean) * (v - mean)).sum() / (n - 1);
        return Math.sqrt(variance / n);
    }

    /** Las mismas condiciones del producto para un juego que nadie del grupo tiene (D-10, D-12), sin el precio. */
    static boolean recommendable(Candidate c) {
        return CandidateFilter.isPlayable(c, false)
                && c.totalReviews() >= RecommendationEngine.MIN_REVIEWS_FOR_UNOWNED
                && c.quality() >= RecommendationEngine.MIN_QUALITY_FOR_UNOWNED;
    }

    // --- Los puntajes que se comparan ---

    /** Lo que hace hoy el producto para una persona sola, sin empuje colaborativo: 80% afinidad y 20% calidad. */
    public static final Scorer CURRENT = (p, c) ->
            RecommendationEngine.AFFINITY_SHARE * RecommendationEngine.affinity(p, c)
                    + RecommendationEngine.QUALITY_SHARE * c.quality();

    /** Lo que hace el motor hoy para una persona sola, con embeddings: es {@link RecommendationEngine}, no una copia. */
    public static Scorer production(GameEmbeddings embeddings) {
        return (p, c) -> RecommendationEngine.soloScore(p, c, RecommendationEngine.Scoring.of(List.of(p), embeddings));
    }

    /** Referencia: lo mejor valorado, sin mirar el gusto de nadie. Si el puntaje no le gana a esto, no aporta. */
    public static final Scorer QUALITY_ONLY = (p, c) -> c.quality();

    /** Solo la similitud de tags. */
    public static final Scorer TAGS_ONLY = (p, c) ->
            TagVector.cosine(p.taste().tagWeights(), c.tags().weights());

    /** Que tan conocido es el juego: el logaritmo de sus reseñas. Lo que a la gente le encanta suele ser popular. */
    public static final Scorer POPULARITY = (p, c) -> Math.log1p(c.totalReviews());

    /** {@link #POPULARITY} llevado a 0 a 1: un juego con 300.000 reseñas vale 1. */
    public static final Scorer POPULARITY_01 = (p, c) -> Math.min(1.0, Math.log1p(c.totalReviews()) / Math.log1p(300_000));

    /**
     * Combina puntajes que ya estan en una escala comparable (0 a 1) con una suma ponderada, sin estandarizar. Es la
     * forma que usa el motor: lo que se evalua tiene que ser la formula de produccion.
     */
    public static Scorer weighted(List<Weighted> parts) {
        return (p, c) -> parts.stream().mapToDouble(w -> w.weight() * w.scorer().score(p, c)).sum();
    }

    /** Solo los generos. */
    public static final Scorer GENRES_ONLY = (p, c) ->
            c.genres().stream().mapToDouble(p.taste()::genreWeight).average().orElse(0);
}
