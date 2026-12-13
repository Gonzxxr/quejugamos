package com.gonza.quejugamos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gonza.quejugamos.support.IntegrationTestBase;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class MigrationTest extends IntegrationTestBase {

    @Test
    void createsAllExpectedTables() {
        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'", String.class);

        assertThat(tables).contains(
                "app_user", "linked_account", "game", "game_external_id", "genre", "tag", "game_genre",
                "game_tag", "library_entry", "playtime_snapshot", "sync_job");
    }

    @Test
    void playtimeSnapshotRoutesRowsToTheMonthlyPartition() {
        long user = createUser("a");
        long game = jdbc.queryForObject("INSERT INTO game (name) VALUES ('g') RETURNING id", Long.class);

        jdbc.update("INSERT INTO playtime_snapshot VALUES (?, ?, DATE '2027-01-15', 10)", user, game);

        String partition = jdbc.queryForObject(
                "SELECT tableoid::regclass::text FROM playtime_snapshot WHERE taken_on = DATE '2027-01-15'",
                String.class);
        assertThat(partition).isEqualTo("playtime_snapshot_2027_01");
    }

    @Test
    void playtimeSnapshotOutsideKnownPartitionsFallsIntoDefaultInsteadOfFailing() {
        long user = createUser("a");
        long game = jdbc.queryForObject("INSERT INTO game (name) VALUES ('g') RETURNING id", Long.class);

        jdbc.update("INSERT INTO playtime_snapshot VALUES (?, ?, DATE '2030-05-01', 10)", user, game);

        String partition = jdbc.queryForObject(
                "SELECT tableoid::regclass::text FROM playtime_snapshot WHERE taken_on = DATE '2030-05-01'",
                String.class);
        assertThat(partition).isEqualTo("playtime_snapshot_default");
    }

    @Test
    void sameAccountCannotBeLinkedTwice() {
        long first = createUser("a");
        long second = createUser("b");
        createSteamAccount(first, "76561198000000001");

        assertThatThrownBy(() -> createSteamAccount(second, "76561198000000001"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void negativePlaytimeIsRejected() {
        long user = createUser("a");
        long game = jdbc.queryForObject("INSERT INTO game (name) VALUES ('g') RETURNING id", Long.class);

        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO library_entry (user_id, game_id, playtime_minutes) VALUES (?, ?, -1)", user, game))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
