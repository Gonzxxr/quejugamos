package com.gonza.quejugamos.recommendation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Las recomendaciones de grupo guardan copias de los datos de cada integrante: el resultado que ve la sala (D-15) y
 * los motivos, con nombre y horas ("..., que Juan jugo 480 horas").
 */
@Component
public class SharedResults {

    private record Stored(long id, String json) {
    }

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public SharedResults(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /**
     * Saca a una persona de las recomendaciones que pidieron otros. Los juegos y el elegido quedan; los motivos y
     * "quien lo tiene" se vacian enteros, porque son textos con nombres y el nombre pudo haber cambiado desde entonces.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void forgetPlayer(long userId) {
        jdbc.sql("""
                UPDATE recommendation_item SET reasons = '[]'
                WHERE recommendation_id IN (SELECT r.id FROM recommendation r
                    JOIN recommendation_member m ON m.recommendation_id = r.id
                    WHERE m.user_id = :u AND r.requested_by <> :u)
                """).param("u", userId).update();
        jdbc.sql("""
                SELECT r.id, r.result::text AS result FROM recommendation r
                JOIN recommendation_member m ON m.recommendation_id = r.id
                WHERE m.user_id = :u AND r.requested_by <> :u AND r.result IS NOT NULL
                """)
                .param("u", userId)
                .query((rs, i) -> new Stored(rs.getLong("id"), rs.getString("result"))).list()
                .forEach(stored -> jdbc.sql("UPDATE recommendation SET result = CAST(:result AS jsonb) WHERE id = :id")
                        .param("result", without(stored.json(), userId)).param("id", stored.id()).update());
    }

    private String without(String stored, long userId) {
        try {
            RecommendationResult result = json.readValue(stored, RecommendationResult.class);
            List<RecommendationResult.Item> items = result.items().stream().map(i -> i.without(userId)).toList();
            return json.writeValueAsString(new RecommendationResult(result.id(), result.mode(), items, result.message()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
