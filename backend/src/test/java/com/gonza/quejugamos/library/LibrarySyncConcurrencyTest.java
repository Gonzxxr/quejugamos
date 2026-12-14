package com.gonza.quejugamos.library;

import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.support.IntegrationTestBase;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Dos usuarios sincronizan a la vez una biblioteca con un juego que todavia no esta en el catalogo.
 * Se fuerza el peor orden posible: la otra transaccion ya creo el juego pero todavia no confirmo.
 */
class LibrarySyncConcurrencyTest extends IntegrationTestBase {

    @Autowired
    LibrarySyncService service;

    @Autowired
    DataSource dataSource;

    @Test
    void aGameCreatedConcurrentlyByAnotherSyncIsReusedInsteadOfFailing() throws Exception {
        long account = createSteamAccount(createUser("gonza"), "76561198000000438");
        ExecutorService pool = Executors.newSingleThreadExecutor();

        try (Connection other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            long otherGameId;
            try (PreparedStatement ps = other.prepareStatement("INSERT INTO game (name) VALUES ('CS2') RETURNING id")) {
                ResultSet rs = ps.executeQuery();
                rs.next();
                otherGameId = rs.getLong(1);
            }
            try (PreparedStatement ps = other.prepareStatement(
                    "INSERT INTO game_external_id (game_id, provider, external_id) VALUES (?, 'STEAM', '730')")) {
                ps.setLong(1, otherGameId);
                ps.executeUpdate();
            }

            // Este sync no ve el juego (no esta confirmado), intenta crearlo y queda esperando el bloqueo.
            Future<?> sync = pool.submit(() -> service.apply(account, LibraryFetchResult.publicProfile(
                    List.of(new OwnedGame("730", "CS2", 600, 0, Instant.parse("2026-12-01T00:00:00Z"))))));
            Thread.sleep(500);
            assertThat(sync.isDone()).as("el sync deberia estar esperando a la otra transaccion").isFalse();

            other.commit();
            sync.get(10, TimeUnit.SECONDS);

            assertThat(jdbc.queryForObject("SELECT count(*) FROM game", Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT game_id FROM library_entry", Long.class)).isEqualTo(otherGameId);
        } finally {
            pool.shutdownNow();
        }
    }
}
