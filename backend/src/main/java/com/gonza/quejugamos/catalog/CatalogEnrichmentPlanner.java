package com.gonza.quejugamos.catalog;

import com.gonza.quejugamos.ingestion.SyncJobType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Decide que juegos hay que (re)enriquecer y los encola: la ficha de la tienda ({@code CATALOG_ENRICH}) y los
 * tags de la comunidad ({@code GAME_TAGS}). Cada cosa se pide si nunca se hizo, si tiene mas de 30 dias, o si
 * la fuente no la tenia y pasaron mas de 7 dias (por si volvio). Primero van los juegos de las bibliotecas y
 * despues los mas populares en general; dentro de la misma prioridad, los que pidio mas gente (D-43).
 */
@Service
public class CatalogEnrichmentPlanner {

    static final int ENRICHED_TTL_DAYS = 30;
    static final int UNAVAILABLE_TTL_DAYS = 7;
    private static final int CHUNK = 1000;

    private static final String NEEDS_TAGS = """
            (g.tags_status = 'PENDING'
             OR (g.tags_status = 'DONE' AND g.tags_at < now() - make_interval(days => %d))
             OR (g.tags_status = 'UNAVAILABLE' AND g.tags_at < now() - make_interval(days => %d)))
            """.formatted(ENRICHED_TTL_DAYS, UNAVAILABLE_TTL_DAYS);

    private static final String NEEDS_ENRICHMENT = """
            (g.enrichment_status = 'PENDING'
             OR (g.enrichment_status = 'ENRICHED' AND g.enriched_at < now() - make_interval(days => %d))
             OR (g.enrichment_status = 'UNAVAILABLE' AND g.enriched_at < now() - make_interval(days => %d)))
            """.formatted(ENRICHED_TTL_DAYS, UNAVAILABLE_TTL_DAYS);

    private final JdbcClient jdbc;

    public CatalogEnrichmentPlanner(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Encola la ficha de la tienda y los tags de los juegos de la lista que lo necesiten.
     * @return cuantos trabajos nuevos se crearon
     */
    @Transactional
    public int enqueueNeeded(Collection<Long> gameIds, int priority) {
        return enqueueNeeded(gameIds, priority, SyncJobType.CATALOG_ENRICH, NEEDS_ENRICHMENT)
                + enqueueNeeded(gameIds, priority, SyncJobType.GAME_TAGS, NEEDS_TAGS);
    }

    private int enqueueNeeded(Collection<Long> gameIds, int priority, SyncJobType type, String needs) {
        List<Long> ids = new ArrayList<>(gameIds);
        int created = 0;
        for (int from = 0; from < ids.size(); from += CHUNK) {
            // Si el juego ya estaba en la cola, suma demanda y, si hace falta, sube de prioridad (D-43):
            // un juego que trae mucha gente pasa adelante, y uno que encolo el barrido no queda al fondo
            // cuando lo necesita un usuario. xmax = 0 distingue las filas nuevas de las actualizadas.
            created += (int) jdbc.sql("""
                    INSERT INTO sync_job (type, subject_id, priority)
                    SELECT :type, g.id, :priority FROM game g
                    WHERE g.id IN (:ids) AND %s
                    ON CONFLICT (type, subject_id) WHERE status IN ('PENDING', 'RUNNING') DO UPDATE SET
                        demand = sync_job.demand + 1,
                        priority = LEAST(sync_job.priority, EXCLUDED.priority)
                    RETURNING (xmax = 0) AS inserted
                    """.formatted(needs))
                    .param("type", type.name())
                    .param("priority", priority)
                    .param("ids", ids.subList(from, Math.min(from + CHUNK, ids.size())))
                    .query((rs, i) -> rs.getBoolean("inserted"))
                    .list().stream().filter(Boolean::booleanValue).count();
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
        return enqueueMostOwned(limit, priority, SyncJobType.CATALOG_ENRICH, NEEDS_ENRICHMENT)
                + enqueueMostOwned(limit, priority, SyncJobType.GAME_TAGS, NEEDS_TAGS);
    }

    private int enqueueMostOwned(int limit, int priority, SyncJobType type, String needs) {
        return jdbc.sql("""
                INSERT INTO sync_job (type, subject_id, priority)
                SELECT :type, g.id, :priority FROM game g
                LEFT JOIN game_popularity o ON o.game_id = g.id
                WHERE %s
                ORDER BY COALESCE(o.owners, 0) DESC, g.owners_estimate DESC NULLS LAST, g.id
                LIMIT :limit
                ON CONFLICT (type, subject_id) WHERE status IN ('PENDING', 'RUNNING') DO NOTHING
                """.formatted(needs))
                .param("type", type.name())
                .param("priority", priority)
                .param("limit", limit)
                .update();
    }
}
