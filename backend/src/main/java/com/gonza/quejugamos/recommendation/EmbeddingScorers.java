package com.gonza.quejugamos.recommendation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Puntajes de gusto basados en embeddings (D-29): comparan el juego entero (generos, tags y descripcion) con lo que la
 * persona juega, en vez de contar tags en comun.
 *
 * <p>Cada juego que jugo pesa {@code log(1 + horas)} (x1,5 si lo jugo hace poco), igual que en {@link TasteProfile}.
 * Los vectores tienen norma 1, asi que el producto punto es el coseno.
 */
public final class EmbeddingScorers {

    private EmbeddingScorers() {
    }

    /** Un juego que la persona jugo, con su vector y cuanto pesa. */
    private record Liked(float[] vector, double weight) {
    }

    /** Un solo vector de gusto: el promedio de lo que juega. Un jugador con gustos muy distintos queda "en el medio". */
    public static OfflineEvaluation.Scorer meanVector(Map<Long, float[]> embeddings) {
        return (p, c) -> {
            float[] g = embeddings.get(c.gameId());
            if (g == null) {
                return 0;
            }
            double[] taste = null;
            double total = 0;
            for (Liked l : liked(p, embeddings)) {
                if (taste == null) {
                    taste = new double[l.vector().length];
                }
                for (int i = 0; i < taste.length; i++) {
                    taste[i] += l.weight() * l.vector()[i];
                }
                total += l.weight();
            }
            if (taste == null) {
                return 0;
            }
            double dot = 0;
            double norm = 0;
            for (int i = 0; i < taste.length; i++) {
                dot += taste[i] * g[i];
                norm += taste[i] * taste[i];
            }
            return norm == 0 ? 0 : dot / Math.sqrt(norm);
        };
    }

    /**
     * Compara el juego con cada uno de los que la persona jugo y promedia las similitudes dando mas peso a los mas
     * parecidos (un softmax con temperatura {@code tau}). Con {@code tau} grande es el promedio ponderado; con
     * {@code tau} chico, el juego mas parecido manda: sirve para quien juega cosas muy distintas, porque un juego de
     * granjas se mide contra sus juegos de granjas y no contra el promedio con sus shooters.
     */
    public static OfflineEvaluation.Scorer attention(Map<Long, float[]> embeddings, double tau) {
        return (p, c) -> {
            float[] g = embeddings.get(c.gameId());
            if (g == null) {
                return 0;
            }
            double num = 0;
            double den = 0;
            for (Liked l : liked(p, embeddings)) {
                double sim = dot(g, l.vector());
                double w = l.weight() * Math.exp((sim - 1) / tau);
                num += w * sim;
                den += w;
            }
            return den == 0 ? 0 : num / den;
        };
    }

    /** Pasa una similitud al rango 0 a 1: {@code lo} (lo que da un juego sin relacion) vale 0 y {@code hi}, 1. */
    public static OfflineEvaluation.Scorer calibrated(OfflineEvaluation.Scorer raw, double lo, double hi) {
        return (p, c) -> Math.max(0, Math.min(1, (raw.score(p, c) - lo) / (hi - lo)));
    }

    private static List<Liked> liked(Player p, Map<Long, float[]> embeddings) {
        List<Liked> out = new ArrayList<>();
        for (OwnedGameStats own : p.library().values()) {
            float[] v = embeddings.get(own.gameId());
            if (v == null || own.minutes() <= 0 || CandidateFilter.looksLikeSoftware(own.genres())) {
                continue;
            }
            double w = Math.log1p(own.hours()) * (own.minutesLastTwoWeeks() > 0 ? TasteProfile.RECENT_MULTIPLIER : 1.0);
            out.add(new Liked(v, w));
        }
        return out;
    }

    static double dot(float[] a, float[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) {
            s += a[i] * b[i];
        }
        return s;
    }
}
