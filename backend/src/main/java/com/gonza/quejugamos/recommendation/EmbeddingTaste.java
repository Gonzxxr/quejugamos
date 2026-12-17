package com.gonza.quejugamos.recommendation;

import java.util.ArrayList;
import java.util.List;

/**
 * El gusto de una persona visto con embeddings (D-29): sus juegos con su vector y cuanto pesa cada uno
 * ({@code log(1 + horas)}, x1,5 si lo jugo hace poco, como en {@link TasteProfile}).
 *
 * <p>Para medir un juego se lo compara con cada juego de la persona y se promedian las similitudes dando mas peso a los
 * mas parecidos (un softmax con temperatura {@value #TAU}). Asi quien juega cosas muy distintas no queda "en el medio":
 * un juego de granjas se mide contra sus juegos de granjas y no contra el promedio con sus shooters.
 *
 * <p>Se arma una vez por persona y pedido, no por juego.
 */
final class EmbeddingTaste {

    static final double TAU = 0.1;
    /** Similitud (bge-small) de un juego sin relacion: el percentil 25 a 50 de las similitudes reales. */
    static final double LO = 0.5;
    /** Similitud de un juego muy parecido a lo que se juega. */
    static final double HI = 0.9;

    private final List<float[]> vectors = new ArrayList<>();
    private final List<Double> weights = new ArrayList<>();

    private EmbeddingTaste() {
    }

    static EmbeddingTaste of(Player p, GameEmbeddings embeddings) {
        EmbeddingTaste taste = new EmbeddingTaste();
        for (OwnedGameStats own : p.library().values()) {
            float[] v = embeddings.get(own.gameId());
            // El software (Wallpaper Engine y similares) no dice nada del gusto, igual que en TasteProfile.
            if (v == null || own.minutes() <= 0 || CandidateFilter.looksLikeSoftware(own.genres())) {
                continue;
            }
            taste.vectors.add(v);
            taste.weights.add(Math.log1p(own.hours()) * (own.minutesLastTwoWeeks() > 0 ? TasteProfile.RECENT_MULTIPLIER : 1.0));
        }
        return taste;
    }

    boolean isEmpty() {
        return vectors.isEmpty();
    }

    /** Similitud del juego con el gusto de la persona, sin ajustar (el coseno ponderado, de -1 a 1). */
    double similarity(float[] game) {
        double num = 0;
        double den = 0;
        for (int i = 0; i < vectors.size(); i++) {
            double sim = dot(game, vectors.get(i));
            double w = weights.get(i) * Math.exp((sim - 1) / TAU);
            num += w * sim;
            den += w;
        }
        return den == 0 ? 0 : num / den;
    }

    /** {@link #similarity} llevada a 0 a 1. */
    double affinity(float[] game) {
        if (game == null) {
            return 0;
        }
        return Math.max(0, Math.min(1, (similarity(game) - LO) / (HI - LO)));
    }

    private static double dot(float[] a, float[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) {
            s += a[i] * b[i];
        }
        return s;
    }
}
