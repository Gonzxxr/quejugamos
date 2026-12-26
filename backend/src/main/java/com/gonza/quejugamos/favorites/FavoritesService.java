package com.gonza.quejugamos.favorites;

import com.gonza.quejugamos.common.BadRequestException;
import com.gonza.quejugamos.recommendation.CandidateFilter;
import com.gonza.quejugamos.recommendation.Player;
import com.gonza.quejugamos.recommendation.RecommendationData;
import com.gonza.quejugamos.recommendation.TagVector;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los juegos que la persona dice que le gustan (D-50): elegirlos, buscarlos y las sugerencias para empezar. */
@Service
public class FavoritesService {

    public static final int MIN = 3;
    public static final int MAX = 10;
    static final int SUGGESTIONS = 24;
    static final int SEARCH_LIMIT = 20;
    static final int SEARCH_MIN_CHARS = 2;
    static final int SEARCH_MAX_CHARS = 60;
    /** De cuantos juegos (los de mas duenos) salen las sugerencias. */
    private static final int SUGGESTION_POOL = 300;
    /**
     * Cuantas sugerencias pueden compartir uno de sus 5 tags principales. Mirando solo el primero, con el catalogo real
     * salian casi todos shooters y juegos de accion (medido el 26 dic 2026).
     */
    private static final int MAX_PER_TAG = 3;

    /** Un juego que se puede elegir: con ficha y que no sea software. */
    private static final String PICKABLE = """
            g.kind = 'GAME' AND g.enrichment_status = 'ENRICHED'
            AND NOT EXISTS (SELECT 1 FROM game_genre gg JOIN genre ge ON ge.id = gg.genre_id
                            WHERE gg.game_id = g.id AND lower(ge.name) IN (:software))
            """;

    private final JdbcClient jdbc;

    private final RecommendationData data;

    public FavoritesService(JdbcClient jdbc, RecommendationData data) {
        this.jdbc = jdbc;
        this.data = data;
    }

    /**
     * @param needed si conviene pedirle que elija: Steam no nos dice ninguna hora jugada suya
     * @param active si lo que elija cuenta en sus recomendaciones (deja de contar cuando ya jugo varios juegos)
     */
    public record Favorites(boolean needed, boolean active, List<GameCard> games) {
    }

    @Transactional(readOnly = true)
    public Favorites of(long userId) {
        boolean played = jdbc.sql("SELECT EXISTS (SELECT 1 FROM library_entry WHERE user_id = :u AND playtime_minutes > 0)")
                .param("u", userId).query(Boolean.class).single();
        List<GameCard> games = jdbc.sql("""
                SELECT g.id, g.name, g.cover_url FROM user_favorite_game f JOIN game g ON g.id = f.game_id
                WHERE f.user_id = :u ORDER BY g.name, g.id
                """).param("u", userId).query(FavoritesService::card).list();
        boolean active = data.loadPlayers(List.of(userId)).stream().anyMatch(Player::favoritesCount);
        return new Favorites(!played, active, games);
    }

    /** Reemplaza la lista: de {@value #MIN} a {@value #MAX} juegos, o ninguno para borrarla. */
    @Transactional
    public Favorites replace(long userId, List<Long> gameIds) {
        // En orden, para que dos pedidos a la vez no se bloqueen entre si.
        Set<Long> ids = new TreeSet<>(gameIds);
        if (!ids.isEmpty() && (ids.size() < MIN || ids.size() > MAX)) {
            throw new BadRequestException("Elegí entre " + MIN + " y " + MAX + " juegos");
        }
        if (!ids.isEmpty()) {
            int valid = jdbc.sql("SELECT count(*) FROM game g WHERE g.id IN (:ids) AND " + PICKABLE)
                    .param("ids", ids).param("software", CandidateFilter.SOFTWARE_GENRES).query(Integer.class).single();
            if (valid != ids.size()) {
                throw new BadRequestException("Alguno de esos juegos no está en el catálogo");
            }
        }
        // Dos "Listo" seguidos: el segundo espera al primero en vez de chocar con sus filas.
        jdbc.sql("SELECT id FROM app_user WHERE id = :u FOR UPDATE").param("u", userId).query(Long.class).optional();
        jdbc.sql("DELETE FROM user_favorite_game WHERE user_id = :u").param("u", userId).update();
        for (Long id : ids) {
            jdbc.sql("INSERT INTO user_favorite_game (user_id, game_id) VALUES (:u, :g)")
                    .param("u", userId).param("g", id).update();
        }
        return of(userId);
    }

    /** Busca por nombre en nuestro catalogo; primero los que empiezan asi y despues los mas conocidos. */
    @Transactional(readOnly = true)
    public List<GameCard> search(String query) {
        String q = query == null ? "" : query.strip();
        if (q.length() < SEARCH_MIN_CHARS || q.length() > SEARCH_MAX_CHARS) {
            throw new BadRequestException("Escribí entre " + SEARCH_MIN_CHARS + " y " + SEARCH_MAX_CHARS + " letras");
        }
        // % y _ se buscan tal cual, no como comodines.
        String literal = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return jdbc.sql("SELECT g.id, g.name, g.cover_url FROM game g WHERE g.name ILIKE :any AND " + PICKABLE + """
                ORDER BY (g.name ILIKE :start) DESC, g.owners_estimate DESC NULLS LAST, g.name, g.id
                LIMIT :limit
                """)
                .param("any", "%" + literal + "%").param("start", literal + "%")
                .param("software", CandidateFilter.SOFTWARE_GENRES).param("limit", SEARCH_LIMIT)
                .query(FavoritesService::card).list();
    }

    /** Juegos muy conocidos y de tipos distintos, para elegir sin tener que escribir. */
    @Transactional(readOnly = true)
    public List<GameCard> suggestions() {
        record Known(GameCard card, List<String> tags) {
        }
        List<Known> known = jdbc.sql("""
                SELECT k.id, k.name, k.cover_url,
                       ARRAY(SELECT t.name FROM game_tag gt JOIN tag t ON t.id = gt.tag_id
                             WHERE gt.game_id = k.id AND lower(t.name) NOT IN (:notTaste)
                             ORDER BY gt.votes DESC, t.name LIMIT 5) AS tags
                FROM (SELECT g.id, g.name, g.cover_url,
                             COALESCE(g.positive_reviews, 0) + COALESCE(g.negative_reviews, 0) AS reviews
                      FROM game g WHERE g.cover_url IS NOT NULL AND %s
                      ORDER BY g.owners_estimate DESC NULLS LAST, reviews DESC, g.id
                      LIMIT :pool) k
                ORDER BY k.reviews DESC, k.id
                """.formatted(PICKABLE))
                .param("notTaste", TagVector.NOT_TASTE).param("software", CandidateFilter.SOFTWARE_GENRES)
                .param("pool", SUGGESTION_POOL)
                .query((rs, i) -> new Known(card(rs, i), List.of((String[]) rs.getArray("tags").getArray()))).list();
        Map<String, Integer> perTag = new HashMap<>();
        List<GameCard> out = new ArrayList<>();
        for (Known k : known) {
            // Sin tags no aporta nada al gusto.
            if (out.size() < SUGGESTIONS && !k.tags().isEmpty()
                    && k.tags().stream().allMatch(t -> perTag.getOrDefault(t, 0) < MAX_PER_TAG)) {
                out.add(k.card());
                k.tags().forEach(t -> perTag.merge(t, 1, Integer::sum));
            }
        }
        return out;
    }

    private static GameCard card(ResultSet rs, int row) throws SQLException {
        return new GameCard(rs.getLong("id"), rs.getString("name"), rs.getString("cover_url"));
    }
}
