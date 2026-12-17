package com.gonza.quejugamos.recommendation;

import java.util.Map;

/**
 * Los vectores de significado de los juegos (D-29), por id de juego, con norma 1. Vacio si todavia no se calcularon:
 * en ese caso el motor se comporta como antes (D-12), sin embeddings.
 */
public record GameEmbeddings(Map<Long, float[]> vectors) {

    public static final GameEmbeddings NONE = new GameEmbeddings(Map.of());

    public GameEmbeddings {
        vectors = Map.copyOf(vectors);
    }

    public boolean isEmpty() {
        return vectors.isEmpty();
    }

    /** null si ese juego todavia no tiene vector. */
    public float[] get(long gameId) {
        return vectors.get(gameId);
    }
}
