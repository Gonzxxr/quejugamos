package com.gonza.quejugamos.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.support.CatalogSeeder;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class RecommendationDataTest extends IntegrationTestBase {

    @Autowired
    RecommendationData data;

    CatalogSeeder seed;
    long gonza;
    long juan;

    @BeforeEach
    void setUp() {
        seed = new CatalogSeeder(jdbc);
        gonza = createUser("Gonza");
        juan = createUser("Juan");
    }

    private List<String> candidates(List<Long> users) {
        return data.loadCandidates(users, "AR").stream().map(Candidate::name).sorted().toList();
    }

    @Test
    void playersComeWithGenresTagsNamesAndHours() {
        long vs = seed.game("Vampire Survivors", false, "coop", "Action", "Indie");
        seed.tags(vs, "Roguelike", "Bullet Hell");
        seed.owns(gonza, vs, 47);

        Player p = data.loadPlayers(List.of(gonza)).get(0);

        OwnedGameStats own = p.library().get(vs);
        assertThat(own.name()).isEqualTo("Vampire Survivors");
        assertThat(own.minutes()).isEqualTo(47 * 60);
        assertThat(own.genres()).containsExactlyInAnyOrder("Action", "Indie");
        assertThat(own.tags().weights()).containsOnlyKeys("Roguelike", "Bullet Hell");
        assertThat(p.taste().tagWeight("Roguelike")).isEqualTo(1.0);
    }

    @Test
    void playersComeBackInTheRequestedOrderAndUnknownIdsAreSkipped() {
        assertThat(data.loadPlayers(List.of(juan, 9999L, gonza))).extracting(Player::displayName).containsExactly("Juan", "Gonza");
        assertThat(data.loadPlayers(List.of(juan)).get(0).library()).isEmpty();
    }

    @Test
    void popularGamesNobodyOwnsAreCandidates() {
        seed.game("Popular", false, "coop", "Action");

        assertThat(candidates(List.of(gonza))).containsExactly("Popular");
    }

    @Test
    void gamesSomeonePlayedMoreThanTwoHoursAreNotCandidatesButBarelyPlayedOnesAre() {
        long played = seed.game("Jugado", false, "coop", "Action");
        long barely = seed.game("Apenas", false, "coop", "Action");
        seed.owns(juan, played, 3);
        seed.ownsMinutes(gonza, barely, 90);

        assertThat(candidates(List.of(gonza, juan))).containsExactly("Apenas");
        assertThat(candidates(List.of(gonza))).containsExactly("Apenas", "Jugado");
    }

    @Test
    void ownedGamesAreCandidatesEvenIfTheyAreNotPopular() {
        long obscure = seed.game("Oscuro", false, "single", "Action");
        jdbc.update("UPDATE game SET owners_estimate = NULL WHERE id = ?", obscure);
        seed.ownsMinutes(gonza, obscure, 0);

        assertThat(candidates(List.of(gonza))).containsExactly("Oscuro");
        assertThat(candidates(List.of(juan))).isEmpty();
    }

    @Test
    void onlyTheMostPopularEnterFromTheCatalog() {
        for (int i = 0; i < RecommendationData.POPULAR_LIMIT + 10; i++) {
            long id = seed.game("Juego " + i, false, "single", "Action");
            seed.owners(id, 1000 + i);
        }

        List<String> names = candidates(List.of(gonza));

        assertThat(names).hasSize(RecommendationData.POPULAR_LIMIT).doesNotContain("Juego 0", "Juego 9");
    }

    @Test
    void candidatesCarryTagsPricesAndReviews() {
        long g = seed.game("Con todo", false, "single,coop", "Action", "RPG");
        seed.tags(g, "Roguelike", "Co-op", "Bullet Hell").price(g, 499, 20).reviews(g, 900, 100);
        jdbc.update("UPDATE game_mode SET vr_only = true WHERE game_id = ?", g);

        Candidate c = data.loadCandidates(List.of(gonza), "AR").get(0);

        assertThat(c.genres()).containsExactlyInAnyOrder("Action", "RPG");
        // "Co-op" dice como se juega, no que tipo de juego es: no cuenta como gusto.
        assertThat(c.tags().weights().keySet()).containsExactly("Roguelike", "Bullet Hell");
        assertThat(c.modes().vrOnly()).isTrue();
        assertThat(c.priceUsdCents()).isEqualTo(499);
        assertThat(c.discountPercent()).isEqualTo(20);
        assertThat(c.priceArs()).isNull();
        assertThat(c.positiveReviews()).isEqualTo(900);
        assertThat(c.modes().coopOnline()).isTrue();
    }

    @Test
    void pricesFromAnotherRegionAreIgnored() {
        long g = seed.game("Juego", false, "single", "Action");
        jdbc.update("INSERT INTO price_current (game_id, region, final_usd_cents, initial_usd_cents) VALUES (?, 'BR', 100, 100)", g);

        assertThat(data.loadCandidates(List.of(gonza), "AR").get(0).priceUsdCents()).isNull();
    }

    @Test
    void gamesWithoutAFichaOrThatAreNotGamesAreNotCandidates() {
        long pending = jdbc.queryForObject("INSERT INTO game (name, owners_estimate) VALUES ('Sin ficha', 5000000) RETURNING id", Long.class);
        long dlc = seed.game("Un DLC", false, "single", "Action");
        jdbc.update("UPDATE game SET kind = 'DLC' WHERE id = ?", dlc);
        seed.ownsMinutes(gonza, pending, 0);

        assertThat(candidates(List.of(gonza))).isEmpty();
    }

    /** Un reloj que el test adelanta a mano. */
    static final class ManualClock extends Clock {
        Instant now = Instant.parse("2026-12-18T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void theCatalogIsKeptInMemoryUntilItExpires() {
        ManualClock clock = new ManualClock();
        RecommendationData cached = new RecommendationData(JdbcClient.create(jdbc), "fake", clock, Duration.ofMinutes(5));
        seed.game("Viejo", false, "coop", "Action");
        assertThat(cached.loadCandidates(List.of(gonza), "AR", false)).extracting(Candidate::name).containsExactly("Viejo");

        long nuevo = seed.game("Nuevo", false, "coop", "Action");
        clock.now = clock.now.plus(Duration.ofMinutes(4));
        assertThat(cached.loadCandidates(List.of(gonza), "AR", false)).extracting(Candidate::name).containsExactly("Viejo");

        clock.now = clock.now.plus(Duration.ofMinutes(1));
        assertThat(cached.loadCandidates(List.of(gonza), "AR", false)).extracting(Candidate::name)
                .containsExactlyInAnyOrder("Viejo", "Nuevo");
        assertThat(nuevo).isPositive();
    }

    @Test
    void whatEachUserOwnsAndPlayedIsAlwaysFreshEvenWithTheCatalogInMemory() {
        ManualClock clock = new ManualClock();
        RecommendationData cached = new RecommendationData(JdbcClient.create(jdbc), "fake", clock, Duration.ofMinutes(5));
        long g = seed.game("Juego", false, "coop", "Action");
        assertThat(cached.loadCandidates(List.of(gonza), "AR", false)).hasSize(1);

        seed.owns(gonza, g, 10);

        assertThat(cached.loadCandidates(List.of(gonza), "AR", false)).isEmpty();
        assertThat(cached.loadCandidates(List.of(gonza), "AR", true)).extracting(Candidate::name).containsExactly("Juego");
    }

    @Test
    void anotherRegionDoesNotReuseTheCatalogInMemory() {
        ManualClock clock = new ManualClock();
        RecommendationData cached = new RecommendationData(JdbcClient.create(jdbc), "fake", clock, Duration.ofMinutes(5));
        long g = seed.game("Juego", false, "single", "Action");
        seed.price(g, 499, 0);
        jdbc.update("INSERT INTO price_current (game_id, region, final_usd_cents, initial_usd_cents) VALUES (?, 'BR', 100, 100)", g);

        assertThat(cached.loadCandidates(List.of(gonza), "AR", false).get(0).priceUsdCents()).isEqualTo(499);
        assertThat(cached.loadCandidates(List.of(gonza), "BR", false).get(0).priceUsdCents()).isEqualTo(100);
    }

    /**
     * La consulta de candidatos de antes del 18 dic 2026, que filtraba en la base. El filtro en memoria tiene que dar
     * exactamente los mismos juegos.
     */
    private static final String OLD_CANDIDATES = """
            WITH played AS (
                SELECT DISTINCT game_id FROM library_entry WHERE user_id IN (:ids) AND playtime_minutes > :newMax
            ), owned AS (
                SELECT DISTINCT game_id FROM library_entry WHERE user_id IN (:ids)
            ), popular AS (
                SELECT id AS game_id FROM game
                WHERE kind = 'GAME' AND enrichment_status = 'ENRICHED' AND owners_estimate IS NOT NULL
                ORDER BY owners_estimate DESC, id LIMIT :popularLimit
            )
            SELECT g.id FROM game g JOIN game_mode m ON m.game_id = g.id
            WHERE g.kind = 'GAME' AND g.enrichment_status = 'ENRICHED'
              AND (:fromLibraries OR g.id NOT IN (SELECT game_id FROM played))
              AND (g.id IN (SELECT game_id FROM owned) OR (NOT :fromLibraries AND g.id IN (SELECT game_id FROM popular)))
            """;

    @Test
    void filteringInMemoryGivesTheSameGamesAsTheOldQuery() {
        java.util.Random random = new java.util.Random(18);
        long ana = createUser("Ana");
        List<Long> users = List.of(gonza, juan, ana);
        for (int i = 0; i < RecommendationData.POPULAR_LIMIT + 200; i++) {
            long id = seed.game("Juego " + i, false, "coop", "Action");
            int kind = random.nextInt(20);
            if (kind == 0) {
                jdbc.update("UPDATE game SET owners_estimate = NULL WHERE id = ?", id);
            } else if (kind == 1) {
                jdbc.update("UPDATE game SET kind = 'DLC' WHERE id = ?", id);
            } else {
                seed.owners(id, random.nextInt(1_000_000));
            }
            for (long user : users) {
                if (random.nextInt(40) == 0) {
                    seed.ownsMinutes(user, id, random.nextInt(4) == 0 ? 0 : random.nextInt(400));
                }
            }
        }
        JdbcClient client = JdbcClient.create(jdbc);
        for (List<Long> group : List.of(List.of(gonza), List.of(juan), List.of(gonza, juan), users)) {
            for (boolean fromLibraries : List.of(false, true)) {
                List<Long> expected = client.sql(OLD_CANDIDATES)
                        .param("ids", group)
                        .param("newMax", RecommendationEngine.NEW_GAME_MAX_MINUTES)
                        .param("popularLimit", RecommendationData.POPULAR_LIMIT)
                        .param("fromLibraries", fromLibraries)
                        .query(Long.class).list();
                assertThat(data.loadCandidates(group, "AR", fromLibraries)).extracting(Candidate::gameId)
                        .as("grupo %s, fromLibraries %s", group, fromLibraries)
                        .containsExactlyInAnyOrderElementsOf(expected);
                assertThat(expected).isNotEmpty();
            }
        }
    }

    private void embed(long gameId, float... v) {
        jdbc.update("""
                INSERT INTO game_embedding (game_id, model, text_hash, embedding) VALUES (?, 'fake', 'h', ?::real[])
                ON CONFLICT (game_id) DO UPDATE SET embedding = EXCLUDED.embedding, created_at = clock_timestamp()""",
                gameId, java.util.Arrays.toString(v).replace('[', '{').replace(']', '}'));
    }

    @Test
    void theVectorsAreTheSameObjectWhileTheTableDoesNotChange() {
        ManualClock clock = new ManualClock();
        RecommendationData cached = new RecommendationData(JdbcClient.create(jdbc), "fake", clock, Duration.ofMinutes(5));
        long a = seed.game("A", false, "coop", "Action");
        long b = seed.game("B", false, "coop", "Action");
        embed(a, 1, 0);
        GameEmbeddings first = cached.loadEmbeddings();

        // Pasados los 5 minutos se vuelve a mirar la tabla, pero si no cambio es el mismo objeto (D-39).
        clock.now = clock.now.plus(Duration.ofMinutes(6));
        assertThat(cached.loadEmbeddings()).isSameAs(first);

        embed(b, 0, 1);
        clock.now = clock.now.plus(Duration.ofMinutes(6));
        GameEmbeddings withNew = cached.loadEmbeddings();
        assertThat(withNew).isNotSameAs(first);
        assertThat(withNew.get(b)).containsExactly(0, 1);

        embed(b, 1, 1);
        clock.now = clock.now.plus(Duration.ofMinutes(6));
        GameEmbeddings changed = cached.loadEmbeddings();
        assertThat(changed).isNotSameAs(withNew);
        assertThat(changed.get(b)).containsExactly(1, 1);

        jdbc.update("DELETE FROM game_embedding WHERE game_id = ?", a);
        clock.now = clock.now.plus(Duration.ofMinutes(6));
        assertThat(cached.loadEmbeddings().get(a)).isNull();
    }
}
