package com.gonza.quejugamos.sim;

import com.gonza.quejugamos.catalog.CatalogEntry;
import com.gonza.quejugamos.catalog.CatalogSource;
import com.gonza.quejugamos.catalog.GameModes;
import com.gonza.quejugamos.catalog.GameTags;
import com.gonza.quejugamos.catalog.ListedGame;
import com.gonza.quejugamos.catalog.PopularitySource;
import com.gonza.quejugamos.catalog.TopSellersSource;
import com.gonza.quejugamos.catalog.Requirements;
import com.gonza.quejugamos.identity.FriendsSource;
import com.gonza.quejugamos.identity.PlayerProfile;
import com.gonza.quejugamos.identity.ProfileSource;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.library.LibraryFetchResult;
import com.gonza.quejugamos.library.LibrarySource;
import com.gonza.quejugamos.library.OwnedGame;
import com.gonza.quejugamos.pricing.PriceInfo;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Steam falso para la simulacion de carga (perfil {@code sim}): responde al instante con datos inventados y
 * deterministas (mismo Steam ID, misma biblioteca). Nunca llama a nada real; los limites de pedidos son los de siempre.
 *
 * <p>Bibliotecas: tamano lognormal (mediana {@value #MEDIAN_LIBRARY}); cada juego sale del catalogo, pesado por resenas
 * (lo popular aparece mas), o con probabilidad {@value #UNKNOWN_SHARE} de un "long tail" de juegos que el catalogo no
 * tiene, con distribucion Zipf: los primeros los tiene mucha gente, los ultimos casi nadie.
 */
@Component
@Profile("sim")
@Primary
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SimSteam implements LibrarySource, PopularitySource, TopSellersSource {

    static final int MEDIAN_LIBRARY = 60;
    static final double UNKNOWN_SHARE = 0.35;
    static final int LONG_TAIL = 60_000;
    static final long LONG_TAIL_FIRST_APP_ID = 9_000_000;

    private final JdbcClient jdbc;
    private volatile List<String> catalogAppIds;
    private volatile double[] catalogCumulative;
    private final double[] zipfCumulative = new double[LONG_TAIL];
    private volatile List<String> tagNames;
    final AtomicLong calls = new AtomicLong();

    public SimSteam(JdbcClient jdbc) {
        this.jdbc = jdbc;
        double sum = 0;
        for (int i = 0; i < LONG_TAIL; i++) {
            sum += 1.0 / (i + 1);
            zipfCumulative[i] = sum;
        }
        for (int i = 0; i < LONG_TAIL; i++) {
            zipfCumulative[i] /= sum;
        }
    }

    @Override
    public Provider provider() {
        return Provider.STEAM;
    }

    private synchronized void loadCatalog() {
        if (catalogAppIds != null) {
            return;
        }
        List<String> ids = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        jdbc.sql("""
                SELECT x.external_id, 1 + COALESCE(g.positive_reviews, 0) + COALESCE(g.negative_reviews, 0) AS w
                FROM game g JOIN game_external_id x ON x.game_id = g.id AND x.provider = 'STEAM'
                WHERE x.external_id::bigint < :first
                """).param("first", LONG_TAIL_FIRST_APP_ID).query(rs -> {
            ids.add(rs.getString(1));
            weights.add(Math.sqrt(rs.getDouble(2)));
        });
        double[] cum = new double[ids.size()];
        double s = 0;
        for (int i = 0; i < cum.length; i++) {
            s += weights.get(i);
            cum[i] = s;
        }
        for (int i = 0; i < cum.length; i++) {
            cum[i] /= s;
        }
        tagNames = jdbc.sql("SELECT name FROM tag ORDER BY id").query(String.class).list();
        catalogCumulative = cum;
        catalogAppIds = ids;
    }

    private static int pick(double[] cumulative, double u) {
        int i = java.util.Arrays.binarySearch(cumulative, u);
        return Math.min(cumulative.length - 1, i >= 0 ? i : -i - 1);
    }

    @Override
    public LibraryFetchResult fetch(String steamId) {
        calls.incrementAndGet();
        loadCatalog();
        Random r = new Random(steamId.hashCode());
        int size = (int) Math.max(5, Math.min(800, Math.round(MEDIAN_LIBRARY * Math.exp(r.nextGaussian()))));
        Set<String> appIds = new LinkedHashSet<>();
        while (appIds.size() < size) {
            appIds.add(r.nextDouble() < UNKNOWN_SHARE
                    ? String.valueOf(LONG_TAIL_FIRST_APP_ID + pick(zipfCumulative, r.nextDouble()))
                    : catalogAppIds.get(pick(catalogCumulative, r.nextDouble())));
        }
        List<OwnedGame> games = new ArrayList<>();
        for (String id : appIds) {
            int minutes = r.nextDouble() < 0.3 ? 0 : (int) Math.round(120 * Math.exp(1.5 * r.nextGaussian()));
            games.add(new OwnedGame(id, "Sim " + id, minutes, r.nextDouble() < 0.05 ? 60 : 0, null));
        }
        return LibraryFetchResult.publicProfile(games);
    }

    @Override
    public List<ListedGame> topSellers(int page) {
        return List.of();
    }

    @Override
    public Optional<GameTags> details(String appId) {
        calls.incrementAndGet();
        loadCatalog();
        Random r = new Random(appId.hashCode() * 31L);
        Map<String, Integer> tags = new LinkedHashMap<>();
        int n = 8 + r.nextInt(12);
        for (int i = 0; i < n; i++) {
            tags.put(tagNames.get(r.nextInt(tagNames.size())), 50 + r.nextInt(2000));
        }
        return Optional.of(new GameTags(tags, 500 + r.nextInt(20000), r.nextInt(3000), 50_000));
    }

    /** Perfil falso: un nombre, sin avatar. */
    @Component
    @Profile("sim")
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public static class SimProfiles implements ProfileSource {
        @Override
        public Provider provider() {
            return Provider.STEAM;
        }

        @Override
        public Optional<PlayerProfile> fetch(String steamId) {
            return Optional.of(new PlayerProfile("Sim " + steamId.substring(steamId.length() - 4), null));
        }
    }

    /** Sin amigos. */
    @Component
    @Profile("sim")
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public static class SimFriends implements FriendsSource {
        @Override
        public Provider provider() {
            return Provider.STEAM;
        }

        @Override
        public Optional<List<String>> fetch(String steamId) {
            return Optional.of(List.of());
        }
    }

    /** Ficha de tienda inventada para cualquier app id. */
    @Component
    @Profile("sim")
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public static class SimStore implements CatalogSource {
        @Override
        public Provider provider() {
            return Provider.STEAM;
        }

        @Override
        public Optional<CatalogEntry> fetch(String appId) {
            Random r = new Random(appId.hashCode());
            List<String> genres = List.of(List.of("Action", "Indie", "Strategy", "RPG", "Simulation", "Casual", "Adventure")
                    .get(r.nextInt(7)));
            boolean multi = r.nextBoolean();
            GameModes modes = new GameModes(true, multi, multi, multi, false, false, false, false);
            PriceInfo price = r.nextDouble() < 0.2 ? null : new PriceInfo(99 + r.nextInt(2900), 2999, 0);
            return Optional.of(new CatalogEntry(appId, "Sim " + appId, "game", price == null, false, LocalDate.of(2020, 1, 1),
                    "Juego simulado", "Juego simulado para la prueba de carga", null, null, genres, modes,
                    new Requirements(4096, null, null, null, null, null, null), price));
        }
    }
}
