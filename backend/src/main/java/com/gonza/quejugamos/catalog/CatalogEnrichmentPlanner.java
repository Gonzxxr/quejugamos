package com.gonza.quejugamos.catalog;

import com.gonza.quejugamos.ingestion.SyncJobType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Decide que juegos hay que (re)enriquecer y los encola. Un juego necesita enriquecerse si nunca se hizo,
 * si la ficha tiene mas de 30 dias, o si la plataforma no la tenia y pasaron mas de 7 dias (por si volvio).
 */
@Service
public class CatalogEnrichmentPlanner {

    static final int ENRICHED_TTL_DAYS = 30;
    static final int UNAVAILABLE_TTL_DAYS = 7;
    private static final int CHUNK = 1000;

    private static final String NEEDS_ENRICHMENT = """
            (g.enrichment_status = 'PENDING'
             OR (g.enrichment_status = 'ENRICHED' AND g.enriched_at < now() - make_interval(days => %d))
             OR (g.enrichment_status = 'UNAVAILABLE' AND g.enriched_at < now() - make_interval(days => %d)))
            """.formatted(ENRICHED_TTL_DAYS, UNAVAILABLE_TTL_DAYS);

    private final JdbcClient jdbc;

    public CatalogEnrichmentPlanner(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Encola los juegos de la lista que lo necesiten. @return cuantos trabajos nuevos se crearon */
    @Transactional
    public int enqueueNeeded(Collection<Long> gameIds, int priority) {
        List<Long> ids = new ArrayList<>(gameIds);
        int created = 0;
        for (int from = 0; from < ids.size(); from += CHUNK) {
            created += jdbc.sql("""
                    INSERT INTO sync_job (type, subject_id, priority)
                    SELECT :type, g.id, :priority FROM game g
                    WHERE g.id IN (:ids) AND %s
                    ON CONFLICT (type, subject_id) WHERE status IN ('PENDING', 'RUNNING') DO NOTHING
                    """.formatted(NEEDS_ENRICHMENT))
                    .param("type", SyncJobType.CATALOG_ENRICH.name())
                    .param("priority", priority)
                    .param("ids", ids.subList(from, Math.min(from + CHUNK, ids.size())))
                    .update();
        }
        return created;
    }

    /**
     * Encola hasta {@code limit} juegos que lo necesiten, empezando por los que tienen mas duenos: los
     * que aparecen en muchas bibliotecas son los que mas importan. La cantidad de duenos sale de la vista
     * {@code game_popularity}, que se refresca cada pocas horas. @return cuantos trabajos nuevos se crearon
     */
    @Transactional
    public int enqueueMostOwned(int limit, int priority) {
        return jdbc.sql("""
                INSERT INTO sync_job (type, subject_id, priority)
                SELECT :type, g.id, :priority FROM game g
                LEFT JOIN game_popularity o ON o.game_id = g.id
                WHERE %s
                ORDER BY COALESCE(o.owners, 0) DESC, g.id
                LIMIT :limit
                ON CONFLICT (type, subject_id) WHERE status IN ('PENDING', 'RUNNING') DO NOTHING
                """.formatted(NEEDS_ENRICHMENT))
                .param("type", SyncJobType.CATALOG_ENRICH.name())
                .param("priority", priority)
                .param("limit", limit)
                .update();
    }
}
