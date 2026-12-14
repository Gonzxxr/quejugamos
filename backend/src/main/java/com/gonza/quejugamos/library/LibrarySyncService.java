package com.gonza.quejugamos.library;

import com.gonza.quejugamos.catalog.CatalogEnrichmentPlanner;
import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.identity.LinkedAccount;
import com.gonza.quejugamos.identity.LinkedAccountRepository;
import com.gonza.quejugamos.identity.ProfileVisibility;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.identity.SyncStatus;
import com.gonza.quejugamos.ingestion.SyncJobQueue;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Aplica a la base el resultado de pedirle una biblioteca a una plataforma: crea los juegos
 * que faltan en el catalogo, actualiza la biblioteca y registra un snapshot del tiempo jugado
 * solo cuando cambio.
 */
@Service
public class LibrarySyncService {

    private static final int CHUNK = 1000;

    private final LinkedAccountRepository accounts;
    private final JdbcClient jdbc;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;
    private final CatalogEnrichmentPlanner catalogPlanner;

    public LibrarySyncService(
            LinkedAccountRepository accounts,
            JdbcClient jdbc,
            JdbcTemplate jdbcTemplate,
            Clock clock,
            CatalogEnrichmentPlanner catalogPlanner) {
        this.accounts = accounts;
        this.jdbc = jdbc;
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
        this.catalogPlanner = catalogPlanner;
    }

    @Transactional
    public void apply(long linkedAccountId, LibraryFetchResult result) {
        LinkedAccount account = accounts.findById(linkedAccountId)
                .orElseThrow(() -> new NotFoundException("Cuenta vinculada", linkedAccountId));
        Instant now = clock.instant();

        account.setProfileVisibility(result.visibility());
        account.setLastSyncedAt(now);

        if (result.visibility() == ProfileVisibility.PRIVATE) {
            // Perfil privado: no hay datos nuevos y no se borra lo que ya teniamos.
            account.setSyncStatus(SyncStatus.PRIVATE_PROFILE);
            return;
        }

        Map<String, Long> gameIds = resolveGameIds(account.getProvider(), result.games());
        Map<Long, Integer> current = currentPlaytimes(account.getUserId());
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);

        List<Object[]> snapshots = new ArrayList<>();
        List<Object[]> entries = new ArrayList<>();
        OffsetDateTime nowTs = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);

        for (OwnedGame game : result.games()) {
            long gameId = gameIds.get(game.externalGameId());
            Integer before = current.get(gameId);
            if (before == null || before != game.playtimeMinutes()) {
                snapshots.add(new Object[] {account.getUserId(), gameId, today, game.playtimeMinutes()});
            }
            entries.add(new Object[] {
                account.getUserId(),
                gameId,
                game.playtimeMinutes(),
                game.playtime2WeeksMinutes(),
                game.lastPlayedAt() == null ? null : OffsetDateTime.ofInstant(game.lastPlayedAt(), ZoneOffset.UTC),
                nowTs
            });
        }

        jdbcTemplate.batchUpdate("""
                INSERT INTO playtime_snapshot (user_id, game_id, taken_on, playtime_minutes)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id, game_id, taken_on) DO UPDATE SET playtime_minutes = EXCLUDED.playtime_minutes
                """, snapshots);

        jdbcTemplate.batchUpdate("""
                INSERT INTO library_entry
                    (user_id, game_id, playtime_minutes, playtime_2weeks_minutes, last_played_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id, game_id) DO UPDATE SET
                    playtime_minutes = EXCLUDED.playtime_minutes,
                    playtime_2weeks_minutes = EXCLUDED.playtime_2weeks_minutes,
                    last_played_at = EXCLUDED.last_played_at,
                    updated_at = EXCLUDED.updated_at
                """, entries);

        removeGamesNoLongerOwned(account.getUserId(), current.keySet(), gameIds.values());

        // Los juegos que todavia no tienen ficha (o la tienen vieja) se encolan para completarla.
        catalogPlanner.enqueueNeeded(gameIds.values(), SyncJobQueue.PRIORITY_CATALOG_FOR_USER);

        account.setSyncStatus(SyncStatus.OK);
    }

    /** Devuelve el id interno de cada juego, creando en el catalogo los que todavia no existen. */
    private Map<String, Long> resolveGameIds(Provider provider, List<OwnedGame> games) {
        Map<String, Long> ids = new HashMap<>();
        List<String> externalIds = games.stream().map(OwnedGame::externalGameId).distinct().toList();

        for (int from = 0; from < externalIds.size(); from += CHUNK) {
            List<String> chunk = externalIds.subList(from, Math.min(from + CHUNK, externalIds.size()));
            jdbc.sql("SELECT external_id, game_id FROM game_external_id WHERE provider = :p AND external_id IN (:ids)")
                    .param("p", provider.name())
                    .param("ids", chunk)
                    .query((rs, i) -> Map.entry(rs.getString("external_id"), rs.getLong("game_id")))
                    .list()
                    .forEach(e -> ids.put(e.getKey(), e.getValue()));
        }

        for (OwnedGame game : games) {
            if (ids.containsKey(game.externalGameId())) {
                continue;
            }
            ids.put(game.externalGameId(), createOrReuse(provider, game));
        }
        return ids;
    }

    /**
     * Crea el juego en el catalogo. Si otro sync lo creo al mismo tiempo (los dos vieron que faltaba), el
     * insert del id externo espera a que esa transaccion confirme y no hace nada; en ese caso se descarta la
     * fila propia y se usa la del otro. Asi dos usuarios con el mismo juego nuevo no se rompen el sync.
     */
    private long createOrReuse(Provider provider, OwnedGame game) {
        long gameId = jdbc.sql("INSERT INTO game (name) VALUES (:name) RETURNING id")
                .param("name", truncate(game.name()))
                .query(Long.class)
                .single();
        Optional<Long> inserted = jdbc.sql("""
                INSERT INTO game_external_id (game_id, provider, external_id) VALUES (:g, :p, :e)
                ON CONFLICT (provider, external_id) DO NOTHING
                RETURNING game_id
                """)
                .param("g", gameId)
                .param("p", provider.name())
                .param("e", game.externalGameId())
                .query(Long.class)
                .optional();
        if (inserted.isPresent()) {
            return gameId;
        }
        jdbc.sql("DELETE FROM game WHERE id = :id").param("id", gameId).update();
        return jdbc.sql("SELECT game_id FROM game_external_id WHERE provider = :p AND external_id = :e")
                .param("p", provider.name())
                .param("e", game.externalGameId())
                .query(Long.class)
                .single();
    }

    private Map<Long, Integer> currentPlaytimes(long userId) {
        Map<Long, Integer> map = new HashMap<>();
        jdbc.sql("SELECT game_id, playtime_minutes FROM library_entry WHERE user_id = :u")
                .param("u", userId)
                .query((rs, i) -> Map.entry(rs.getLong("game_id"), rs.getInt("playtime_minutes")))
                .list()
                .forEach(e -> map.put(e.getKey(), e.getValue()));
        return map;
    }

    /**
     * Saca de la biblioteca lo que ya no vino en la respuesta (reembolsos, juegos retirados de la cuenta).
     * Solo se llama con un perfil publico: uno privado no dice nada de lo que tiene. El historial de horas
     * ({@code playtime_snapshot}) se conserva.
     */
    private void removeGamesNoLongerOwned(long userId, Collection<Long> before, Collection<Long> now) {
        Set<Long> gone = new HashSet<>(before);
        gone.removeAll(now);
        List<Long> list = new ArrayList<>(gone);
        for (int from = 0; from < list.size(); from += CHUNK) {
            jdbc.sql("DELETE FROM library_entry WHERE user_id = :u AND game_id IN (:ids)")
                    .param("u", userId)
                    .param("ids", list.subList(from, Math.min(from + CHUNK, list.size())))
                    .update();
        }
    }

    private static String truncate(String name) {
        if (name == null || name.isBlank()) {
            return "(sin nombre)";
        }
        return name.length() <= 300 ? name : name.substring(0, 300);
    }
}
