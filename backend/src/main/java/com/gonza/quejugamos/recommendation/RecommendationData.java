package com.gonza.quejugamos.recommendation;

import com.gonza.quejugamos.catalog.GameModes;
import com.gonza.quejugamos.hardware.GpuMatcher;
import com.gonza.quejugamos.hardware.GpuModel;
import com.gonza.quejugamos.hardware.UserHardware;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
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

    /** Juegos populares (por duenos estimados) que entran como candidatos ademas de los de las bibliotecas. */
    static final int POPULAR_LIMIT = 3000;

    /**
     * Los 20 tags mas votados del juego {@code g.id}, como arrays paralelos de nombres y votos. Se traen 20 para que,
     * sacando los que no son gusto (ver {@link TagVector#NOT_TASTE}), queden hasta 15.
     */
    private static final String TAGS_OF_GAME = """
            COALESCE((SELECT array_agg(x.name ORDER BY x.votes DESC, x.name) FROM (
                SELECT t.name, gt.votes FROM game_tag gt JOIN tag t ON t.id = gt.tag_id
                WHERE gt.game_id = %1$s ORDER BY gt.votes DESC, t.name LIMIT 20) x), '{}') AS tag_names,
            COALESCE((SELECT array_agg(x.votes ORDER BY x.votes DESC, x.name) FROM (
                SELECT t.name, gt.votes FROM game_tag gt JOIN tag t ON t.id = gt.tag_id
                WHERE gt.game_id = %1$s ORDER BY gt.votes DESC, t.name LIMIT 20) x), '{}') AS tag_votes
            """;

    /** Las columnas y uniones de un candidato; el %s es el trozo de tags (ver {@link #TAGS_OF_GAME}). */
    private static final String CANDIDATE_SELECT = """
                SELECT g.id, g.name, g.is_free, g.cover_url, g.metacritic_score, g.positive_reviews, g.negative_reviews,
                       m.singleplayer, m.multiplayer, m.coop, m.coop_online, m.coop_local, m.pvp, m.pvp_online, m.pvp_local, m.vr_only,
                       p.final_usd_cents, p.discount_percent,
                       r.min_gpu_tier, r.min_gpu_name, r.min_gpu_estimated, r.min_cpu_tier, r.min_ram_mb,
                       COALESCE((SELECT array_agg(ge.name) FROM game_genre gg JOIN genre ge ON ge.id = gg.genre_id
                                 WHERE gg.game_id = g.id), '{}') AS genres,
                       %s
                FROM game g
                JOIN game_mode m ON m.game_id = g.id
                LEFT JOIN price_current p ON p.game_id = g.id AND p.region = :region
                LEFT JOIN game_requirements r ON r.game_id = g.id
                """;

    /** Cada cuanto se vuelven a leer los vectores: cambian solo cuando el worker calcula juegos nuevos. */
    private static final long EMBEDDINGS_TTL_MILLIS = 5 * 60_000L;

    private final JdbcClient jdbc;
    private final String embeddingModel;
    private volatile GameEmbeddings embeddings;
    private volatile long embeddingsLoadedAt;

    public RecommendationData(JdbcClient jdbc,
            @org.springframework.beans.factory.annotation.Value("${quejugamos.embeddings.model:bge-small-en-v1.5}") String embeddingModel) {
        this.jdbc = jdbc;
        this.embeddingModel = embeddingModel;
    }

    /**
     * Los vectores de los juegos calculados con el modelo actual (D-29). Se guardan en memoria unos minutos: son unos
     * 6 MB que casi nunca cambian, y leerlos en cada pedido costaria mas que el resto de la recomendacion.
     */
    public GameEmbeddings loadEmbeddings() {
        long now = System.currentTimeMillis();
        GameEmbeddings current = embeddings;
        if (current != null && now - embeddingsLoadedAt < EMBEDDINGS_TTL_MILLIS) {
            return current;
        }
        Map<Long, float[]> vectors = new HashMap<>();
        jdbc.sql("SELECT game_id, embedding FROM game_embedding WHERE model = :model")
                .param("model", embeddingModel)
                .query(rs -> {
                    Float[] boxed = (Float[]) rs.getArray("embedding").getArray();
                    float[] v = new float[boxed.length];
                    for (int i = 0; i < v.length; i++) {
                        v[i] = boxed[i];
                    }
                    vectors.put(rs.getLong("game_id"), v);
                });
        embeddings = new GameEmbeddings(vectors);
        embeddingsLoadedAt = now;
        return embeddings;
    }

    /** Los jugadores con su biblioteca (generos, tags y horas de cada juego), en el orden pedido. */
    public List<Player> loadPlayers(List<Long> userIds) {
        TagRarity rarity = rarity();
        Map<Long, Hardware> hardware = loadHardware(userIds);
        Map<Long, String> names = new LinkedHashMap<>();
        Map<Long, Map<Long, OwnedGameStats>> libraries = new HashMap<>();
        jdbc.sql("""
                SELECT u.id AS user_id, u.display_name, e.game_id, g.name AS game_name,
                       e.playtime_minutes, e.playtime_2weeks_minutes,
                       COALESCE((SELECT array_agg(ge.name) FROM game_genre gg JOIN genre ge ON ge.id = gg.genre_id
                                 WHERE gg.game_id = e.game_id), '{}') AS genres,
                       %s
                FROM app_user u
                LEFT JOIN library_entry e ON e.user_id = u.id
                LEFT JOIN game g ON g.id = e.game_id
                WHERE u.id IN (:ids)
                """.formatted(TAGS_OF_GAME.formatted("e.game_id")))
                .param("ids", userIds)
                .query(rs -> {
                    long userId = rs.getLong("user_id");
                    names.put(userId, rs.getString("display_name"));
                    Map<Long, OwnedGameStats> library = libraries.computeIfAbsent(userId, k -> new HashMap<>());
                    long gameId = rs.getLong("game_id");
                    if (!rs.wasNull()) {
                        library.put(gameId, new OwnedGameStats(gameId, rs.getString("game_name"), strings(rs.getArray("genres")),
                                tags(rs, rarity), rs.getInt("playtime_minutes"), rs.getInt("playtime_2weeks_minutes")));
                    }
                });
        return userIds.stream()
                .filter(names::containsKey)
                .map(id -> Player.of(id, names.get(id), libraries.getOrDefault(id, Map.of())).withHardware(hardware.get(id)))
                .toList();
    }

    /**
     * Todo el catalogo enriquecido, tal como lo ve el motor y sin sacar nada: lo usa la evaluacion offline, que necesita
     * tambien los juegos que alguien ya tiene. El precio en pesos no se completa.
     */
    public List<Candidate> loadCatalog(String region) {
        TagRarity rarity = rarity();
        return jdbc.sql(CANDIDATE_SELECT.formatted(TAGS_OF_GAME.formatted("g.id"))
                + "WHERE g.kind = 'GAME' AND g.enrichment_status = 'ENRICHED' ORDER BY g.id")
                .param("region", region)
                .query((rs, i) -> candidate(rs, rarity))
                .list();
    }

    /** La PC de cada jugador que dio permiso, en niveles calculados con la tabla actual (D-17). */
    Map<Long, Hardware> loadHardware(List<Long> userIds) {
        GpuMatcher gpus = GpuMatcher.standard();
        Map<Long, Hardware> out = new HashMap<>();
        jdbc.sql("SELECT user_id, gpu_raw, gpu_manual_name, cpu_raw, ram_mb FROM user_hardware WHERE user_id IN (:ids)")
                .param("ids", userIds)
                .query(rs -> {
                    Array raw = rs.getArray("gpu_raw");
                    UserHardware hw = new UserHardware(raw == null ? List.of() : List.of((String[]) raw.getArray()),
                            rs.getString("gpu_manual_name"), rs.getString("cpu_raw"), rs.getObject("ram_mb", Integer.class));
                    var gpu = hw.gpu(gpus);
                    var cpu = hw.cpuTier();
                    out.put(rs.getLong("user_id"), new Hardware(gpu.map(GpuModel::tier).orElse(null),
                            gpu.map(GpuModel::label).orElse(null), cpu.isPresent() ? cpu.getAsInt() : null, hw.ramMb()));
                });
        return out;
    }

    /**
     * Candidatos: los juegos populares del catalogo mas los que tiene algun integrante, sacando los que alguno
     * ya jugo mas de 2 horas (no son nuevos). El precio en pesos lo completa el servicio.
     */
    public List<Candidate> loadCandidates(List<Long> userIds, String region) {
        return loadCandidates(userIds, region, false);
    }

    /**
     * @param fromLibraries solo los que tiene algun integrante, jugados o no (D-23: "Lo tenemos todos" y "Alguno lo
     *                      tiene"); si no, los nuevos
     */
    public List<Candidate> loadCandidates(List<Long> userIds, String region, boolean fromLibraries) {
        TagRarity rarity = rarity();
        return jdbc.sql("""
                WITH played AS (
                    SELECT DISTINCT game_id FROM library_entry
                    WHERE user_id IN (:ids) AND playtime_minutes > :newMax
                ), owned AS (
                    SELECT DISTINCT game_id FROM library_entry WHERE user_id IN (:ids)
                ), popular AS (
                    SELECT id AS game_id FROM game
                    WHERE kind = 'GAME' AND enrichment_status = 'ENRICHED' AND owners_estimate IS NOT NULL
                    ORDER BY owners_estimate DESC, id
                    LIMIT :popularLimit
                )
                %s
                WHERE g.kind = 'GAME' AND g.enrichment_status = 'ENRICHED'
                  AND (:fromLibraries OR g.id NOT IN (SELECT game_id FROM played))
                  AND (g.id IN (SELECT game_id FROM owned) OR (NOT :fromLibraries AND g.id IN (SELECT game_id FROM popular)))
                """.formatted(CANDIDATE_SELECT.formatted(TAGS_OF_GAME.formatted("g.id"))))
                .param("ids", userIds)
                .param("newMax", RecommendationEngine.NEW_GAME_MAX_MINUTES)
                .param("fromLibraries", fromLibraries)
                .param("popularLimit", POPULAR_LIMIT)
                .param("region", region)
                .query((rs, i) -> candidate(rs, rarity))
                .list();
    }

    private static Candidate candidate(ResultSet rs, TagRarity rarity) throws SQLException {
            Set<String> genres = strings(rs.getArray("genres"));
            return new Candidate(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getBoolean("is_free"),
                rs.getString("cover_url"),
                rs.getObject("metacritic_score", Integer.class),
                genres,
                tags(rs, rarity),
                new GameModes(rs.getBoolean("singleplayer"), rs.getBoolean("multiplayer"), rs.getBoolean("coop"),
                        rs.getBoolean("coop_online"), rs.getBoolean("coop_local"), rs.getBoolean("pvp"),
                        rs.getBoolean("pvp_online"), rs.getBoolean("pvp_local"), rs.getBoolean("vr_only")),
                rs.getObject("final_usd_cents", Integer.class),
                rs.getObject("discount_percent", Integer.class),
                null,
                rs.getObject("positive_reviews", Integer.class),
                rs.getObject("negative_reviews", Integer.class),
                specs(rs),
                Style.of(rawTags(rs), genres));
    }

    private static MinSpecs specs(ResultSet rs) throws SQLException {
        MinSpecs specs = new MinSpecs(rs.getObject("min_gpu_tier", Integer.class), rs.getString("min_gpu_name"),
                rs.getBoolean("min_gpu_estimated"), rs.getObject("min_cpu_tier", Integer.class),
                rs.getObject("min_ram_mb", Integer.class));
        return specs.isEmpty() ? null : specs;
    }

    /** En cuantos juegos aparece cada tag. Son unos cientos de filas: se calcula en cada pedido. */
    TagRarity rarity() {
        Map<String, Integer> counts = new HashMap<>();
        jdbc.sql("SELECT t.name, count(*) AS games FROM game_tag gt JOIN tag t ON t.id = gt.tag_id GROUP BY t.name")
                .query(rs -> {
                    counts.put(rs.getString("name"), rs.getInt("games"));
                });
        Integer games = jdbc.sql("SELECT count(DISTINCT game_id) FROM game_tag").query(Integer.class).single();
        return TagRarity.of(counts, games == null ? 0 : games);
    }

    /** Los tags con votos relativos al principal, sin rareza: para decidir los estilos del juego. */
    private static TagVector rawTags(ResultSet rs) throws SQLException {
        return tags(rs, TagRarity.UNIFORM);
    }

    private static TagVector tags(ResultSet rs, TagRarity rarity) throws SQLException {
        Array names = rs.getArray("tag_names");
        Array votes = rs.getArray("tag_votes");
        if (names == null || votes == null) {
            return TagVector.EMPTY;
        }
        String[] n = (String[]) names.getArray();
        Integer[] v = (Integer[]) votes.getArray();
        Map<String, Integer> map = new LinkedHashMap<>();
        for (int i = 0; i < Math.min(n.length, v.length); i++) {
            map.put(n[i], v[i]);
        }
        return TagVector.fromVotes(map).weighted(rarity);
    }

    private static Set<String> strings(Array array) throws SQLException {
        return array == null ? Set.of() : Set.of((String[]) array.getArray());
    }
}
