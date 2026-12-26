package com.gonza.quejugamos.recommendation;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * El gusto con embeddings de cada persona, guardado entre pedidos (D-39). Medir cada candidato contra cada juego jugado
 * es lo que mas tarda con bibliotecas grandes (unos 450 ms con 275 juegos), y da lo mismo hasta que la persona
 * sincroniza o cambian los vectores: entonces se arma de nuevo.
 *
 * <p>No hace falta avisarle cuando alguien sincroniza: cada pedido arma el gusto (es barato) y lo compara con el
 * guardado; si los juegos, sus pesos o los favoritos (D-50) cambiaron, o los vectores son otros, se descarta.
 */
@Component
class TasteCache {

    /** Cuantas personas se guardan como maximo; cada una ocupa unos cientos de KB (una afinidad por candidato). */
    static final int MAX_USERS = 100;

    private record Entry(GameEmbeddings embeddings, EmbeddingTaste taste) {}

    private final Map<Long, Entry> byUser = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Entry> eldest) {
            return size() > MAX_USERS;
        }
    };

    /** El gusto de la persona: el guardado si sigue valiendo, o uno nuevo que queda guardado. */
    EmbeddingTaste get(Player p, GameEmbeddings embeddings) {
        EmbeddingTaste fresh = EmbeddingTaste.of(p, embeddings);
        synchronized (byUser) {
            Entry known = byUser.get(p.userId());
            // Los vectores se comparan por identidad: RecommendationData devuelve el mismo objeto mientras no cambien.
            if (known != null && known.embeddings() == embeddings && known.taste().sameInputsAs(fresh)) {
                return known.taste();
            }
            byUser.put(p.userId(), new Entry(embeddings, fresh));
            return fresh;
        }
    }

    int size() {
        synchronized (byUser) {
            return byUser.size();
        }
    }
}
