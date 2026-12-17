package com.gonza.quejugamos.embeddings;

import com.gonza.quejugamos.recommendation.TagVector;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Calcula y guarda los embeddings de los juegos, y los lee para el recomendador. Solo el worker calcula (D-06): el
 * recomendador lee los vectores ya guardados, nunca corre el modelo.
 */
@Service
public class GameEmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(GameEmbeddingService.class);

    private record Row(long id, String text, String hash) {
    }

    private final JdbcTemplate jdbc;
    private final EmbeddingProperties properties;
    private TextEmbedder embedder;

    @Autowired
    public GameEmbeddingService(JdbcTemplate jdbc, EmbeddingProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    /** Para probar con un modelo falso, sin los 130 MB del real. */
    GameEmbeddingService(JdbcTemplate jdbc, EmbeddingProperties properties, TextEmbedder embedder) {
        this(jdbc, properties);
        this.embedder = embedder;
    }

    public String model() {
        return properties.model();
    }

    /**
     * Calcula los vectores que faltan o que quedaron viejos (ficha o tags cambiados, o modelo distinto).
     *
     * @return cuantos juegos se calcularon; 0 si no hay nada pendiente o falta el modelo
     */
    public synchronized int refresh(int limit) {
        Optional<TextEmbedder> model = embedder();
        if (model.isEmpty()) {
            return 0;
        }
        List<Row> pending = pending(limit);
        if (pending.isEmpty()) {
            return 0;
        }
        List<float[]> vectors = model.get().embed(pending.stream().map(Row::text).toList());
        jdbc.execute((Connection con) -> {
            try (PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO game_embedding (game_id, model, text_hash, embedding) VALUES (?, ?, ?, ?)
                    ON CONFLICT (game_id) DO UPDATE SET model = EXCLUDED.model, text_hash = EXCLUDED.text_hash,
                        embedding = EXCLUDED.embedding, created_at = now()""")) {
                for (int i = 0; i < pending.size(); i++) {
                    Float[] boxed = new Float[vectors.get(i).length];
                    for (int d = 0; d < boxed.length; d++) {
                        boxed[d] = vectors.get(i)[d];
                    }
                    Array array = con.createArrayOf("float4", boxed);
                    ps.setLong(1, pending.get(i).id());
                    ps.setString(2, properties.model());
                    ps.setString(3, pending.get(i).hash());
                    ps.setArray(4, array);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return null;
        });
        return pending.size();
    }

    /** Los juegos con ficha cuyo vector falta o esta desactualizado, con su texto ya armado. */
    private List<Row> pending(int limit) {
        List<Row> pending = new ArrayList<>();
        jdbc.query("""
                SELECT g.id, g.name, g.short_description, g.description, e.text_hash, e.model,
                       COALESCE((SELECT array_agg(ge.name ORDER BY ge.name) FROM game_genre gg
                                 JOIN genre ge ON ge.id = gg.genre_id WHERE gg.game_id = g.id), '{}') AS genres,
                       COALESCE((SELECT array_agg(x.name ORDER BY x.votes DESC, x.name) FROM (
                                 SELECT t.name, gt.votes FROM game_tag gt JOIN tag t ON t.id = gt.tag_id
                                 WHERE gt.game_id = g.id ORDER BY gt.votes DESC, t.name LIMIT 25) x), '{}') AS tags
                FROM game g
                LEFT JOIN game_embedding e ON e.game_id = g.id
                WHERE g.kind = 'GAME' AND g.enrichment_status = 'ENRICHED'
                ORDER BY g.owners_estimate DESC NULLS LAST, g.id
                """, rs -> {
            if (pending.size() >= limit) {
                return;
            }
            List<String> tags = java.util.Arrays.stream((String[]) rs.getArray("tags").getArray())
                    .filter(t -> !TagVector.NOT_TASTE.contains(t.toLowerCase()))
                    .limit(TagVector.MAX_TAGS)
                    .toList();
            String text = GameText.of(rs.getString("name"), List.of((String[]) rs.getArray("genres").getArray()), tags,
                    rs.getString("short_description"), rs.getString("description"));
            String hash = GameText.hash(properties.model(), text);
            if (!hash.equals(rs.getString("text_hash")) || !properties.model().equals(rs.getString("model"))) {
                pending.add(new Row(rs.getLong("id"), text, hash));
            }
        });
        return pending;
    }

    private Optional<TextEmbedder> embedder() {
        if (embedder != null) {
            return Optional.of(embedder);
        }
        Path dir = properties.modelDir().resolve(properties.model());
        if (!Files.exists(dir.resolve("model.onnx")) || !Files.exists(dir.resolve("tokenizer.json"))) {
            log.warn("Embeddings: falta el modelo en {} (scripts/descargar-modelo.sh); no se calculan vectores", dir);
            return Optional.empty();
        }
        embedder = new OnnxTextEmbedder(properties.model(), dir, properties.pooling(), properties.maxTokens());
        return Optional.of(embedder);
    }
}
