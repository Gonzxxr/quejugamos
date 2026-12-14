package com.gonza.quejugamos.recommendation;

import com.gonza.quejugamos.catalog.GameModes;
import java.sql.Array;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Lee de la base lo que el motor necesita. Nunca llama a APIs externas: todo lo trajo antes el worker. */
@Repository
public class RecommendationData {

    /** Cuantos juegos gratis populares se suman como candidatos ademas de los que el grupo ya tiene. */
    static final int FREE_DISCOVERY_LIMIT = 300;

    private final JdbcClient jdbc;

    public RecommendationData(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Los jugadores con su biblioteca y los generos de cada juego, en el orden pedido. */
    public List<Player> loadPlayers(List<Long> userIds) {
        Map<Long, String> names = new LinkedHashMap<>();
        Map<Long, Map<Long, OwnedGameStats>> libraries = new HashMap<>();
        jdbc.sql("""
                SELECT u.id AS user_id, u.display_name, e.game_id, e.playtime_minutes, e.playtime_2weeks_minutes,
                       COALESCE(array_agg(ge.name) FILTER (WHERE ge.name IS NOT NULL), '{}') AS genres
                FROM app_user u
                LEFT JOIN library_entry e ON e.user_id = u.id
                LEFT JOIN game_genre gg ON gg.game_id = e.game_id
                LEFT JOIN genre ge ON ge.id = gg.genre_id
                WHERE u.id IN (:ids)
                GROUP BY u.id, u.display_name, e.game_id, e.playtime_minutes, e.playtime_2weeks_minutes
                """)
                .param("ids", userIds)
                .query(rs -> {
                    long userId = rs.getLong("user_id");
                    names.put(userId, rs.getString("display_name"));
                    Map<Long, OwnedGameStats> library = libraries.computeIfAbsent(userId, k -> new HashMap<>());
                    long gameId = rs.getLong("game_id");
                    if (!rs.wasNull()) {
                        library.put(gameId, new OwnedGameStats(gameId, genres(rs.getArray("genres")),
                                rs.getInt("playtime_minutes"), rs.getInt("playtime_2weeks_minutes")));
                    }
                });
        List<Player> players = new ArrayList<>();
        for (Long id : userIds) {
            if (names.containsKey(id)) {
                players.add(Player.of(id, names.get(id), libraries.getOrDefault(id, Map.of())));
            }
        }
        return players;
    }

    /**
     * Candidatos: los juegos que tienen todos los jugadores, mas los gratis mas populares. Solo juegos con
     * ficha completa. Si {@code freeOnly}, solo gratis.
     */
    public List<Candidate> loadCandidates(List<Long> userIds, boolean freeOnly) {
        return jdbc.sql("""
                WITH owned_by_all AS (
                    SELECT game_id FROM library_entry WHERE user_id IN (:ids)
                    GROUP BY game_id HAVING count(*) = :members
                ), popular_free AS (
                    SELECT g.id AS game_id FROM game g
                    LEFT JOIN game_popularity p ON p.game_id = g.id
                    WHERE g.is_free AND g.kind = 'GAME' AND g.enrichment_status = 'ENRICHED'
                    ORDER BY COALESCE(p.owners, 0) DESC, g.metacritic_score DESC NULLS LAST, g.id
                    LIMIT :freeLimit
                )
                SELECT g.id, g.name, g.is_free, g.cover_url, g.metacritic_score,
                       m.singleplayer, m.multiplayer, m.coop, m.coop_online, m.coop_local, m.pvp, m.pvp_online, m.pvp_local,
                       COALESCE((SELECT array_agg(ge.name) FROM game_genre gg JOIN genre ge ON ge.id = gg.genre_id
                                 WHERE gg.game_id = g.id), '{}') AS genres
                FROM game g
                JOIN game_mode m ON m.game_id = g.id
                WHERE g.kind = 'GAME' AND g.enrichment_status = 'ENRICHED'
                  AND (g.id IN (SELECT game_id FROM owned_by_all) OR g.id IN (SELECT game_id FROM popular_free))
                  AND (NOT :freeOnly OR g.is_free)
                """)
                .param("ids", userIds)
                .param("members", userIds.size())
                .param("freeLimit", FREE_DISCOVERY_LIMIT)
                .param("freeOnly", freeOnly)
                .query((rs, i) -> new Candidate(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getBoolean("is_free"),
                        rs.getString("cover_url"),
                        (Integer) rs.getObject("metacritic_score", Integer.class),
                        genres(rs.getArray("genres")),
                        new GameModes(rs.getBoolean("singleplayer"), rs.getBoolean("multiplayer"), rs.getBoolean("coop"),
                                rs.getBoolean("coop_online"), rs.getBoolean("coop_local"), rs.getBoolean("pvp"),
                                rs.getBoolean("pvp_online"), rs.getBoolean("pvp_local"))))
                .list();
    }

    private static Set<String> genres(Array array) throws SQLException {
        return array == null ? Set.of() : Set.of((String[]) array.getArray());
    }
}
