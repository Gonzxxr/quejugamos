package com.gonza.quejugamos.library;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.identity.ProfileVisibility;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class LibrarySyncServiceTest extends IntegrationTestBase {

    @Autowired
    LibrarySyncService service;

    @Autowired
    LibraryEntryRepository entries;

    long userId;
    long accountId;

    @BeforeEach
    void setUpAccount() {
        userId = createUser("gonza");
        accountId = createSteamAccount(userId, "76561198000000001");
    }

    private static OwnedGame game(String id, String name, int minutes) {
        return new OwnedGame(id, name, minutes, 0, Instant.parse("2026-12-01T10:00:00Z"));
    }

    @Test
    void firstSyncCreatesGamesEntriesAndSnapshots() {
        service.apply(accountId, LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 600), game("570", "Dota 2", 30))));

        assertThat(count("game")).isEqualTo(2);
        assertThat(count("game_external_id")).isEqualTo(2);
        assertThat(entries.findByUserId(userId)).extracting(LibraryEntry::getPlaytimeMinutes)
                .containsExactlyInAnyOrder(600, 30);
        assertThat(count("playtime_snapshot")).isEqualTo(2);
        assertThat(status()).isEqualTo("OK");
        assertThat(visibility()).isEqualTo("PUBLIC");
        assertThat(jdbc.queryForObject("SELECT last_synced_at IS NOT NULL FROM linked_account", Boolean.class)).isTrue();
    }

    @Test
    void syncingTheSameDataAgainChangesNothing() {
        LibraryFetchResult data = LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 600)));
        service.apply(accountId, data);

        service.apply(accountId, data);

        assertThat(count("game")).isEqualTo(1);
        assertThat(count("library_entry")).isEqualTo(1);
        assertThat(count("playtime_snapshot")).isEqualTo(1);
    }

    @Test
    void changedPlaytimeUpdatesTheEntryAndAddsASnapshotOnlyForThatGame() {
        service.apply(accountId, LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 600), game("570", "Dota 2", 30))));
        // Mover el snapshot de la primera sincronizacion a otro dia para ver el nuevo por separado.
        jdbc.update("UPDATE playtime_snapshot SET taken_on = DATE '2026-12-01'");

        service.apply(accountId, LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 700), game("570", "Dota 2", 30))));

        assertThat(entries.findByUserId(userId)).extracting(LibraryEntry::getPlaytimeMinutes)
                .containsExactlyInAnyOrder(700, 30);
        assertThat(count("playtime_snapshot")).isEqualTo(3);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM playtime_snapshot s
                JOIN game_external_id e ON e.game_id = s.game_id WHERE e.external_id = '570'
                """, Integer.class)).isEqualTo(1);
    }

    @Test
    void gamesAlreadyInTheCatalogAreSharedBetweenUsers() {
        long otherUser = createUser("amigo");
        long otherAccount = createSteamAccount(otherUser, "76561198000000002");

        service.apply(accountId, LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 600))));
        service.apply(otherAccount, LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 50))));

        assertThat(count("game")).isEqualTo(1);
        assertThat(count("library_entry")).isEqualTo(2);
    }

    @Test
    void aNeverPlayedGameKeepsANullLastPlayed() {
        service.apply(accountId, LibraryFetchResult.publicProfile(List.of(new OwnedGame("1", "Nuevo", 0, 0, null))));

        assertThat(entries.findByUserId(userId).get(0).getLastPlayedAt()).isNull();
    }

    @Test
    void aPrivateProfileKeepsWhatWasAlreadyStoredAndFlagsTheAccount() {
        service.apply(accountId, LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 600))));

        service.apply(accountId, LibraryFetchResult.privateProfile());

        assertThat(entries.findByUserId(userId)).hasSize(1);
        assertThat(status()).isEqualTo("PRIVATE_PROFILE");
        assertThat(visibility()).isEqualTo(ProfileVisibility.PRIVATE.name());
    }

    @Test
    void aPrivateProfileCountsAsAnAttemptButNotAsASync() {
        service.apply(accountId, LibraryFetchResult.privateProfile());

        assertThat(jdbc.queryForObject("SELECT last_synced_at IS NULL FROM linked_account", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject("SELECT last_attempted_at IS NOT NULL FROM linked_account", Boolean.class))
                .isTrue();
    }

    @Test
    void aPublicSyncCountsAsBothAnAttemptAndASync() {
        service.apply(accountId, LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 600))));

        assertThat(jdbc.queryForObject(
                "SELECT last_synced_at IS NOT NULL AND last_attempted_at = last_synced_at FROM linked_account",
                Boolean.class)).isTrue();
    }

    @Test
    void aLibraryWithMoreGamesThanOneQueryChunkIsHandled() {
        List<OwnedGame> many = new java.util.ArrayList<>();
        for (int i = 0; i < 2500; i++) {
            many.add(game(String.valueOf(i + 1), "Juego " + i, i));
        }

        service.apply(accountId, LibraryFetchResult.publicProfile(many));
        // Segunda pasada: todos los juegos ya existen y se resuelven por la consulta en tandas.
        service.apply(accountId, LibraryFetchResult.publicProfile(many));

        assertThat(count("game")).isEqualTo(2500);
        assertThat(count("library_entry")).isEqualTo(2500);
    }

    @Test
    void veryLongNamesAreTruncatedAndBlankNamesGetAPlaceholder() {
        service.apply(accountId, LibraryFetchResult.publicProfile(List.of(
                game("1", "x".repeat(500), 1), game("2", "  ", 1))));

        assertThat(jdbc.queryForList("SELECT length(name) FROM game ORDER BY id", Integer.class))
                .containsExactly(300, "(sin nombre)".length());
    }

    @Test
    void unknownAccountFails() {
        assertThatThrownBy(() -> service.apply(9999, LibraryFetchResult.privateProfile()))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void ifSomethingFailsMidwayNothingIsPartiallySaved() {
        // El segundo juego repite un id de plataforma ya usado por otro nombre, pero el fallo
        // provocado es un playtime negativo, que la base rechaza al escribir la biblioteca.
        List<OwnedGame> bad = List.of(game("1", "A", 10), game("2", "B", -5));

        assertThatThrownBy(() -> service.apply(accountId, LibraryFetchResult.publicProfile(bad)))
                .isInstanceOf(RuntimeException.class);

        assertThat(count("game")).isZero();
        assertThat(count("library_entry")).isZero();
        assertThat(status()).isEqualTo("NEVER");
    }

    @Test
    void newGamesAreQueuedForTheirFichaWithUserFacingPriority() {
        service.apply(accountId, LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 600), game("570", "Dota 2", 30))));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM sync_job WHERE type = 'CATALOG_ENRICH'", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT DISTINCT priority FROM sync_job", Integer.class)).isEqualTo(3);
    }

    @Test
    void syncingAgainDoesNotQueueDuplicateFichaJobs() {
        LibraryFetchResult data = LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 600)));
        service.apply(accountId, data);

        service.apply(accountId, data);

        assertThat(jdbc.queryForList("SELECT type FROM sync_job ORDER BY type", String.class))
                .containsExactly("CATALOG_ENRICH", "GAME_TAGS");
    }

    @Test
    void gamesWithAFreshFichaAreNotQueuedAgain() {
        LibraryFetchResult data = LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 600)));
        service.apply(accountId, data);
        jdbc.update("UPDATE game SET enrichment_status = 'ENRICHED', enriched_at = now(), tags_status = 'DONE', tags_at = now()");
        jdbc.update("DELETE FROM sync_job");

        service.apply(accountId, data);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM sync_job", Integer.class)).isZero();
    }

    @Test
    void aGameThatLeftTheLibraryIsRemovedButItsHistoryIsKept() {
        service.apply(accountId, LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 600), game("570", "Dota 2", 30))));

        // Dota 2 ya no viene (reembolso, por ejemplo).
        service.apply(accountId, LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 600))));

        assertThat(entries.findByUserId(userId)).extracting(LibraryEntry::getPlaytimeMinutes).containsExactly(600);
        assertThat(count("playtime_snapshot")).isEqualTo(2);
        assertThat(count("game")).isEqualTo(2);
    }

    @Test
    void aPublicProfileWithNoGamesEmptiesTheLibrary() {
        service.apply(accountId, LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 600))));

        service.apply(accountId, LibraryFetchResult.publicProfile(List.of()));

        assertThat(count("library_entry")).isZero();
    }

    @Test
    void removingGamesOnlyTouchesThatUsersLibrary() {
        long otherAccount = createSteamAccount(createUser("amigo"), "76561198000000002");
        service.apply(accountId, LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 600))));
        service.apply(otherAccount, LibraryFetchResult.publicProfile(List.of(game("730", "CS2", 50))));

        service.apply(accountId, LibraryFetchResult.publicProfile(List.of()));

        assertThat(count("library_entry")).isEqualTo(1);
    }

    @Test
    void aPrivateProfileQueuesNothing() {
        service.apply(accountId, LibraryFetchResult.privateProfile());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM sync_job", Integer.class)).isZero();
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    private String status() {
        return jdbc.queryForObject("SELECT sync_status FROM linked_account", String.class);
    }

    private String visibility() {
        return jdbc.queryForObject("SELECT profile_visibility FROM linked_account", String.class);
    }
}
