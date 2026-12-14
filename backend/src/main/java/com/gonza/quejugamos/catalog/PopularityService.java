package com.gonza.quejugamos.catalog;

import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.identity.Provider;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Guarda lo que trae la fuente de popularidad: juegos nuevos para el catalogo, duenos, resenas y tags. */
@Service
public class PopularityService {

    private final JdbcClient jdbc;
    private final GameRegistry games;

    public PopularityService(JdbcClient jdbc, GameRegistry games) {
        this.jdbc = jdbc;
        this.games = games;
    }

    /**
     * Suma al catalogo los juegos de un listado de populares (quedan PENDING: el barrido los enriquece despues)
     * y actualiza sus duenos y resenas. @return cuantos juegos nuevos se crearon
     */
    @Transactional
    public int applyTopPage(Provider provider, List<PopularGame> page) {
        int created = 0;
        for (PopularGame g : page) {
            GameRegistry.Resolved resolved = games.findOrCreate(provider, g.externalId(), g.name());
            if (resolved.created()) {
                created++;
            }
            updatePopularity(resolved.gameId(), g.ownersEstimate(), g.positiveReviews(), g.negativeReviews());
        }
        return created;
    }

    /** Reemplaza los tags del juego; vacio = la fuente no lo conoce (UNAVAILABLE, se reintenta en una semana). */
    @Transactional
    public void applyTags(long gameId, Optional<GameTags> tags) {
        Boolean exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM game WHERE id = :id)").param("id", gameId)
                .query(Boolean.class).single();
        if (!exists) {
            throw new NotFoundException("Juego", gameId);
        }
        if (tags.isEmpty()) {
            jdbc.sql("UPDATE game SET tags_status = 'UNAVAILABLE', tags_at = now() WHERE id = :id").param("id", gameId).update();
            return;
        }
        GameTags t = tags.get();
        jdbc.sql("DELETE FROM game_tag WHERE game_id = :id").param("id", gameId).update();
        t.tags().forEach((name, votes) -> {
            long tagId = jdbc.sql("""
                    INSERT INTO tag (name) VALUES (:n) ON CONFLICT (name) DO UPDATE SET name = EXCLUDED.name RETURNING id
                    """).param("n", name.length() <= 100 ? name : name.substring(0, 100)).query(Long.class).single();
            jdbc.sql("INSERT INTO game_tag (game_id, tag_id, votes) VALUES (:g, :t, :v) ON CONFLICT DO NOTHING")
                    .param("g", gameId).param("t", tagId).param("v", votes).update();
        });
        updatePopularity(gameId, t.ownersEstimate(), t.positiveReviews(), t.negativeReviews());
        jdbc.sql("UPDATE game SET tags_status = 'DONE', tags_at = now() WHERE id = :id").param("id", gameId).update();
    }

    private void updatePopularity(long gameId, long owners, int positive, int negative) {
        jdbc.sql("""
                UPDATE game SET owners_estimate = :o, positive_reviews = :p, negative_reviews = :n, updated_at = now()
                WHERE id = :id
                """)
                .param("o", Math.max(0, owners)).param("p", Math.max(0, positive)).param("n", Math.max(0, negative))
                .param("id", gameId).update();
    }
}
