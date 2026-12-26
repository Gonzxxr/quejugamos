package com.gonza.quejugamos.recommendation;

import com.gonza.quejugamos.catalog.GameModes;
import com.gonza.quejugamos.hardware.GpuMatcher;
import com.gonza.quejugamos.hardware.GpuModel;
import com.gonza.quejugamos.hardware.UserHardware;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Lee de la base lo que el motor necesita. Nunca llama a APIs externas: todo lo trajo antes el worker. */
@Repository
public class RecommendationData {

    /** Juegos populares (por duenos estimados) que entran como candidatos ademas de los de las bibliotecas. */
    static final int POPULAR_LIMIT = 3000;

    /** Las columnas de tags que deja {@link #TAGS_JOIN}. */
    private static final String TAG_COLUMNS = "COALESCE(tg.names, '{}') AS tag_names, COALESCE(tg.votes, '{}') AS tag_votes";

    /**
     * Los 20 tags mas votados del juego {@code %s}, como arrays paralelos de nombres y votos. Se traen 20 para que,
     * sacando los que no son gusto (ver {@link TagVector#NOT_TASTE}), queden hasta 15. Va como LATERAL para leer los
     * tags una sola vez por juego: con dos subconsultas (una para nombres y otra para votos) la consulta de candidatos
     * tardaba el doble (medido el 18 dic 2026, 275 contra 139 ms).
     */
    private static final String TAGS_JOIN = """
            LEFT JOIN LATERAL (
                SELECT array_agg(x.name ORDER BY x.votes DESC, x.name) AS names,
                       array_agg(x.votes ORDER BY x.votes DESC, x.name) AS votes
                FROM (SELECT t.name, gt.votes FROM game_tag gt JOIN tag t ON t.id = gt.tag_id
                      WHERE gt.game_id = %s ORDER BY gt.votes DESC, t.name LIMIT 20) x) tg ON true
            """;

    /** Las columnas y uniones de un candidato. */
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
                %s""".formatted(TAG_COLUMNS, TAGS_JOIN.formatted("g.id"));

    /** Cada cuanto se vuelven a leer los vectores: cambian solo cuando el worker calcula juegos nuevos. */
    private static final long EMBEDDINGS_TTL_MILLIS = 5 * 60_000L;

    private final JdbcClient jdbc;
    private final String embeddingModel;
    private final Clock clock;
    private final Duration catalogTtl;
    private volatile GameEmbeddings embeddings;
    private volatile long embeddingsLoadedAt;
    private volatile String embeddingsVersion;
    private volatile CatalogSnapshot catalog;
    private volatile CachedRarity rarity;

    public RecommendationData(JdbcClient jdbc,
            @Value("${quejugamos.embeddings.model:bge-small-en-v1.5}") String embeddingModel,
            Clock clock,
            @Value("${quejugamos.recommendation.catalog-cache-ttl:PT5M}") Duration catalogTtl) {
        this.jdbc = jdbc;
        this.embeddingModel = embeddingModel;
        this.clock = clock;
        this.catalogTtl = catalogTtl;
    }

    /**
     * Los vectores de los juegos calculados con el modelo actual (D-29). Se guardan en memoria unos minutos: son unos
     * 6 MB que casi nunca cambian, y leerlos en cada pedido costaria mas que el resto de la recomendacion.
     */
    public GameEmbeddings loadEmbeddings() {
        long now = clock.millis();
        GameEmbeddings current = embeddings;
        if (current != null && now - embeddingsLoadedAt < EMBEDDINGS_TTL_MILLIS) {
            return current;
        }
        // Si la tabla no cambio se devuelve el mismo objeto: el gusto guardado de cada persona (TasteCache, D-39) se
        // descarta cuando los vectores son otros, y no tiene sentido tirarlo cada 5 minutos si nada cambio. Cada alta o
        // cambio de un vector pone created_at = now(), y un borrado baja la cuenta.
        String version = jdbc.sql("SELECT count(*) || '/' || COALESCE(max(created_at)::text, '') FROM game_embedding WHERE model = :model")
                .param("model", embeddingModel)
                .query(String.class).single();
        if (current != null && version.equals(embeddingsVersion)) {
            embeddingsLoadedAt = now;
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
        embeddingsVersion = version;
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
                %s
                WHERE u.id IN (:ids)
                """.formatted(TAG_COLUMNS, TAGS_JOIN.formatted("e.game_id")))
                .param("ids", userIds)
                .query(rs -> {
                    long userId = rs.getLong("user_id");
                    names.put(userId, rs.getString("display_name"));
                    Map<Long, OwnedGameStats> library = libraries.computeIfAbsent(userId, k -> new HashMap<>());
                    long gameId = rs.getLong("game_id");
                    if (!rs.wasNull()) {
                        library.put(gameId, new OwnedGameStats(gameId, rs.getString("game_name"), strings(rs.getArray("genres")),
                                tags(rs, rarity), rs.getInt("playtime_minutes"), rs.getInt("playtime_2weeks_minutes"),
                                rawTags(rs)));
                    }
                });
        Map<Long, Map<Long, OwnedGameStats>> favorites = loadFavorites(userIds, rarity);
        return userIds.stream()
                .filter(names::containsKey)
                .map(id -> Player.of(id, names.get(id), libraries.getOrDefault(id, Map.of()), favorites.getOrDefault(id, Map.of()))
                        .withHardware(hardware.get(id)))
                .toList();
    }

    /** Los juegos que cada uno dijo que le gustan (D-50), todos con el mismo peso. */
    private Map<Long, Map<Long, OwnedGameStats>> loadFavorites(List<Long> userIds, TagRarity rarity) {
        Map<Long, Map<Long, OwnedGameStats>> out = new HashMap<>();
        jdbc.sql("""
                SELECT f.user_id, f.game_id, g.name AS game_name,
                       COALESCE((SELECT array_agg(ge.name) FROM game_genre gg JOIN genre ge ON ge.id = gg.genre_id
                                 WHERE gg.game_id = f.game_id), '{}') AS genres,
                       %s
                FROM user_favorite_game f JOIN game g ON g.id = f.game_id
                %s
                WHERE f.user_id IN (:ids)
                """.formatted(TAG_COLUMNS, TAGS_JOIN.formatted("f.game_id")))
                .param("ids", userIds)
                .query(rs -> {
                    long gameId = rs.getLong("game_id");
                    out.computeIfAbsent(rs.getLong("user_id"), k -> new HashMap<>()).put(gameId, new OwnedGameStats(gameId,
                            rs.getString("game_name"), strings(rs.getArray("genres")), tags(rs, rarity),
                            Player.FAVORITE_MINUTES, 0, rawTags(rs)));
                });
        return out;
    }

    /**
     * Todo el catalogo enriquecido, tal como lo ve el motor y sin sacar nada: lo usa la evaluacion offline, que necesita
     * tambien los juegos que alguien ya tiene. El precio en pesos no se completa. Siempre lee la base.
     */
    public List<Candidate> loadCatalog(String region) {
        return readCatalog(region, rarity());
    }

    private List<Candidate> readCatalog(String region, TagRarity rarity) {
        return jdbc.sql(CANDIDATE_SELECT + "WHERE g.kind = 'GAME' AND g.enrichment_status = 'ENRICHED' ORDER BY g.id")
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
        CatalogSnapshot catalog = catalog(region);
        Set<Long> owned = new HashSet<>();
        Set<Long> played = new HashSet<>();
        jdbc.sql("SELECT game_id, max(playtime_minutes) AS minutes FROM library_entry WHERE user_id IN (:ids) GROUP BY game_id")
                .param("ids", userIds)
                .query(rs -> {
                    long gameId = rs.getLong("game_id");
                    owned.add(gameId);
                    if (rs.getInt("minutes") > RecommendationEngine.NEW_GAME_MAX_MINUTES) {
                        played.add(gameId);
                    }
                });
        List<Candidate> out = new ArrayList<>();
        for (Candidate c : catalog.games()) {
            long id = c.gameId();
            boolean isNew = fromLibraries || !played.contains(id);
            boolean inPool = owned.contains(id) || (!fromLibraries && catalog.popular().contains(id));
            if (isNew && inPool) {
                out.add(c);
            }
        }
        return out;
    }

    /**
     * El catalogo que ve el motor, en memoria unos minutos (como los vectores): es igual para todos y solo cambia
     * cuando el worker sincroniza. Leerlo en cada pedido era casi todo el tiempo de base de una recomendacion
     * (medido el 18 dic 2026). Un juego recien cargado o un precio nuevo tardan a lo sumo {@code catalogTtl} en verse.
     */
    private CatalogSnapshot catalog(String region) {
        CatalogSnapshot current = catalog;
        Instant now = clock.instant();
        if (current != null && current.region().equals(region) && now.isBefore(current.loadedAt().plus(catalogTtl))) {
            return current;
        }
        List<Candidate> games = readCatalog(region, rarity());
        Set<Long> popular = new HashSet<>(jdbc.sql("""
                SELECT id FROM game
                WHERE kind = 'GAME' AND enrichment_status = 'ENRICHED' AND owners_estimate IS NOT NULL
                ORDER BY owners_estimate DESC, id
                LIMIT :popularLimit
                """)
                .param("popularLimit", POPULAR_LIMIT)
                .query(Long.class)
                .list());
        CatalogSnapshot fresh = new CatalogSnapshot(region, games, Set.copyOf(popular), now);
        catalog = fresh;
        return fresh;
    }

    /** Una foto del catalogo: los juegos enriquecidos (orden por id) y cuales entran por populares. */
    private record CatalogSnapshot(String region, List<Candidate> games, Set<Long> popular, Instant loadedAt) {
    }

    private static Candidate candidate(ResultSet rs, TagRarity rarity) throws SQLException {
            Set<String> genres = strings(rs.getArray("genres"));
            TagVector raw = rawTags(rs);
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
                Style.of(raw, genres),
                raw);
    }

    private static MinSpecs specs(ResultSet rs) throws SQLException {
        MinSpecs specs = new MinSpecs(rs.getObject("min_gpu_tier", Integer.class), rs.getString("min_gpu_name"),
                rs.getBoolean("min_gpu_estimated"), rs.getObject("min_cpu_tier", Integer.class),
                rs.getObject("min_ram_mb", Integer.class));
        return specs.isEmpty() ? null : specs;
    }

    /** En cuantos juegos aparece cada tag. Cambia solo con el catalogo: se guarda en memoria como el catalogo. */
    TagRarity rarity() {
        CachedRarity current = rarity;
        Instant now = clock.instant();
        if (current != null && now.isBefore(current.loadedAt().plus(catalogTtl))) {
            return current.value();
        }
        Map<String, Integer> counts = new HashMap<>();
        jdbc.sql("SELECT t.name, count(*) AS games FROM game_tag gt JOIN tag t ON t.id = gt.tag_id GROUP BY t.name")
                .query(rs -> {
                    counts.put(rs.getString("name"), rs.getInt("games"));
                });
        Integer games = jdbc.sql("SELECT count(DISTINCT game_id) FROM game_tag").query(Integer.class).single();
        TagRarity fresh = TagRarity.of(counts, games == null ? 0 : games);
        rarity = new CachedRarity(fresh, now);
        return fresh;
    }

    private record CachedRarity(TagRarity value, Instant loadedAt) {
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
