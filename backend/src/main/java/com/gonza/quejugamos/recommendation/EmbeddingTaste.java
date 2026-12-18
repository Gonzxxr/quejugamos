package com.gonza.quejugamos.recommendation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * El gusto de una persona visto con embeddings (D-29): sus juegos con su vector y cuanto pesa cada uno
 * ({@code log(1 + horas)}, x1,5 si lo jugo hace poco, como en {@link TasteProfile}).
 *
 * <p>Para medir un juego se lo compara con cada juego de la persona y se promedian las similitudes dando mas peso a los
 * mas parecidos (un softmax con temperatura {@value #TAU}). Asi quien juega cosas muy distintas no queda "en el medio":
 * un juego de granjas se mide contra sus juegos de granjas y no contra el promedio con sus shooters.
 *
 * <p>Se arma una vez por persona y se reusa entre pedidos mientras no cambien su biblioteca ni los vectores (D-39, ver
 * {@link TasteCache}): por eso guarda la afinidad de cada juego que ya midio.
 */
final class EmbeddingTaste {

    static final double TAU = 0.1;
    /** Similitud (bge-small) de un juego sin relacion: el percentil 25 a 50 de las similitudes reales. */
    static final double LO = 0.5;
    /** Similitud de un juego muy parecido a lo que se juega. */
    static final double HI = 0.9;

    /**
     * Los vectores de sus juegos, uno detras del otro en un solo arreglo ({@code dim} valores cada uno), y su peso.
     * Juntos en memoria se recorren mucho mas rapido que una lista de arreglos sueltos: es la cuenta mas repetida del
     * motor (cada candidato contra cada juego jugado).
     */
    private final float[] vectors;
    private final double[] weights;
    private final int dim;
    /** Con que se armo: los ids de sus juegos ordenados y el peso de cada uno, para saber si sigue valiendo. */
    private final long[] sortedIds;
    private final double[] sortedWeights;
    /** La afinidad de cada juego ya medido, por id. Es la misma cuenta, asi que da exactamente lo mismo. */
    private final ConcurrentHashMap<Long, Double> affinityByGame = new ConcurrentHashMap<>();

    private EmbeddingTaste(float[] vectors, double[] weights, int dim, long[] ids) {
        this.vectors = vectors;
        this.weights = weights;
        this.dim = dim;
        Integer[] order = new Integer[ids.length];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> Long.compare(ids[a], ids[b]));
        this.sortedIds = new long[ids.length];
        this.sortedWeights = new double[ids.length];
        for (int i = 0; i < order.length; i++) {
            sortedIds[i] = ids[order[i]];
            sortedWeights[i] = weights[order[i]];
        }
    }

    static EmbeddingTaste of(Player p, GameEmbeddings embeddings) {
        List<float[]> liked = new ArrayList<>();
        List<Double> likedWeights = new ArrayList<>();
        List<Long> likedIds = new ArrayList<>();
        for (OwnedGameStats own : p.library().values()) {
            float[] v = embeddings.get(own.gameId());
            // El software (Wallpaper Engine y similares) no dice nada del gusto, igual que en TasteProfile.
            if (v == null || own.minutes() <= 0 || CandidateFilter.looksLikeSoftware(own.genres())) {
                continue;
            }
            liked.add(v);
            likedIds.add(own.gameId());
            likedWeights.add(Math.log1p(own.hours()) * (own.minutesLastTwoWeeks() > 0 ? TasteProfile.RECENT_MULTIPLIER : 1.0));
        }
        int dim = liked.isEmpty() ? 0 : liked.get(0).length;
        float[] flat = new float[liked.size() * dim];
        double[] w = new double[liked.size()];
        for (int i = 0; i < liked.size(); i++) {
            float[] v = liked.get(i);
            if (v.length != dim) {
                throw new IllegalStateException("Vectores de distinto largo: " + v.length + " y " + dim);
            }
            System.arraycopy(v, 0, flat, i * dim, dim);
            w[i] = likedWeights.get(i);
        }
        return new EmbeddingTaste(flat, w, dim, likedIds.stream().mapToLong(Long::longValue).toArray());
    }

    /** Si se armo con los mismos juegos y pesos, sin importar el orden en que vinieron. */
    boolean sameInputsAs(EmbeddingTaste other) {
        return Arrays.equals(sortedIds, other.sortedIds) && Arrays.equals(sortedWeights, other.sortedWeights);
    }

    /** Cuantos juegos tiene medidos en memoria. */
    int memoizedCount() {
        return affinityByGame.size();
    }

    boolean isEmpty() {
        return weights.length == 0;
    }

    /** Similitud del juego con el gusto de la persona, sin ajustar (el coseno ponderado, de -1 a 1). */
    double similarity(float[] game) {
        if (weights.length > 0 && game.length != dim) {
            throw new IllegalArgumentException("Vector de largo " + game.length + ", se esperaba " + dim);
        }
        double num = 0;
        double den = 0;
        for (int i = 0; i < weights.length; i++) {
            double sim = dot(game, vectors, i * dim, dim);
            double w = weights[i] * Math.exp((sim - 1) / TAU);
            num += w * sim;
            den += w;
        }
        return den == 0 ? 0 : num / den;
    }

    /** {@link #affinity(float[])} del juego {@code gameId}, guardada para el proximo pedido. */
    double affinity(long gameId, float[] game) {
        if (game == null) {
            return 0;
        }
        Double known = affinityByGame.get(gameId);
        if (known != null) {
            return known;
        }
        double value = affinity(game);
        affinityByGame.put(gameId, value);
        return value;
    }

    /** {@link #similarity} llevada a 0 a 1. */
    double affinity(float[] game) {
        if (game == null) {
            return 0;
        }
        return Math.max(0, Math.min(1, (similarity(game) - LO) / (HI - LO)));
    }

    /**
     * Producto punto de {@code a} con el tramo de {@code flat} que empieza en {@code offset}. Con cuatro sumas
     * separadas el procesador las hace en paralelo; el orden de las sumas cambia, asi que el resultado puede diferir
     * del de una sola suma en los ultimos decimales (del orden de 1e-15).
     */
    static double dot(float[] a, float[] flat, int offset, int dim) {
        double s0 = 0;
        double s1 = 0;
        double s2 = 0;
        double s3 = 0;
        int i = 0;
        for (; i + 3 < dim; i += 4) {
            s0 += a[i] * flat[offset + i];
            s1 += a[i + 1] * flat[offset + i + 1];
            s2 += a[i + 2] * flat[offset + i + 2];
            s3 += a[i + 3] * flat[offset + i + 3];
        }
        for (; i < dim; i++) {
            s0 += a[i] * flat[offset + i];
        }
        return (s0 + s1) + (s2 + s3);
    }
}
