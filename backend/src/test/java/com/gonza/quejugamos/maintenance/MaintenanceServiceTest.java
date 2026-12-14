package com.gonza.quejugamos.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gonza.quejugamos.support.IntegrationTestBase;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

class MaintenanceServiceTest extends IntegrationTestBase {

    /** Un mes lejano, que cae en la particion DEFAULT, para no chocar con las particiones reales. */
    private static final YearMonth FAR = YearMonth.of(2031, 5);

    @Autowired
    MaintenanceService maintenance;

    @AfterEach
    void dropTestPartitions() {
        // Los tests crean particiones reales; se sacan para que cada test arranque igual.
        for (String name : jdbc.queryForList(
                "SELECT relname FROM pg_class WHERE relname LIKE 'playtime_snapshot_2031_%' AND relkind = 'r'", String.class)) {
            jdbc.execute("DROP TABLE " + name);
        }
    }

    private String partitionOf(String date) {
        return jdbc.queryForObject(
                "SELECT tableoid::regclass::text FROM playtime_snapshot WHERE taken_on = CAST(? AS date)", String.class, date);
    }

    private long[] userAndGame() {
        long user = createUser("u");
        long game = jdbc.queryForObject("INSERT INTO game (name) VALUES ('g') RETURNING id", Long.class);
        return new long[] {user, game};
    }

    // --- particiones ---

    @Test
    void createsTheMonthlyPartitionAndNewRowsGoThere() {
        long[] ug = userAndGame();

        assertThat(maintenance.ensurePartition(FAR)).isTrue();
        jdbc.update("INSERT INTO playtime_snapshot VALUES (?, ?, DATE '2031-05-10', 5)", ug[0], ug[1]);

        assertThat(partitionOf("2031-05-10")).isEqualTo("playtime_snapshot_2031_05");
    }

    @Test
    void isIdempotent() {
        assertThat(maintenance.ensurePartition(FAR)).isTrue();
        assertThat(maintenance.ensurePartition(FAR)).isFalse();
    }

    @Test
    void movesRowsThatFellIntoTheDefaultPartitionWhileItWasMissing() {
        long[] ug = userAndGame();
        jdbc.update("INSERT INTO playtime_snapshot VALUES (?, ?, DATE '2031-05-10', 5)", ug[0], ug[1]);
        jdbc.update("INSERT INTO playtime_snapshot VALUES (?, ?, DATE '2031-06-01', 7)", ug[0], ug[1]);
        assertThat(partitionOf("2031-05-10")).isEqualTo("playtime_snapshot_default");

        maintenance.ensurePartition(FAR);

        assertThat(partitionOf("2031-05-10")).isEqualTo("playtime_snapshot_2031_05");
        // Lo que es de otro mes se queda en la DEFAULT.
        assertThat(partitionOf("2031-06-01")).isEqualTo("playtime_snapshot_default");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM playtime_snapshot", Integer.class)).isEqualTo(2);
    }

    @Test
    void theNewPartitionKeepsTheConstraintsOfTheParent() {
        long[] ug = userAndGame();
        maintenance.ensurePartition(FAR);

        // Clave foranea a game
        assertThatThrownBy(() -> jdbc.update("INSERT INTO playtime_snapshot VALUES (?, 999999, DATE '2031-05-10', 5)", ug[0]))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Clave primaria
        jdbc.update("INSERT INTO playtime_snapshot VALUES (?, ?, DATE '2031-05-10', 5)", ug[0], ug[1]);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO playtime_snapshot VALUES (?, ?, DATE '2031-05-10', 6)", ug[0], ug[1]))
                .isInstanceOf(DataIntegrityViolationException.class);
        // CHECK de horas no negativas
        assertThatThrownBy(() -> jdbc.update("INSERT INTO playtime_snapshot VALUES (?, ?, DATE '2031-05-11', -1)", ug[0], ug[1]))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void upcomingPartitionsCoverTheCurrentMonthAndTheNextThree() {
        maintenance.ensureUpcomingPartitions();

        YearMonth now = YearMonth.now(java.time.ZoneOffset.UTC);
        for (int i = 0; i <= 3; i++) {
            YearMonth m = now.plusMonths(i);
            String name = "playtime_snapshot_%04d_%02d".formatted(m.getYear(), m.getMonthValue());
            assertThat(jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, name)).as(name).isTrue();
        }
    }

    // --- limpieza de la cola ---

    private void job(String status, int daysAgo, long subject) {
        jdbc.update("INSERT INTO sync_job (type, subject_id, status, updated_at) "
                + "VALUES ('LIBRARY_SYNC', ?, ?, now() - make_interval(days => ?))", subject, status, daysAgo);
    }

    @Test
    void removesOldFinishedJobsButKeepsRecentOnesAndAnythingStillPending() {
        job("DONE", 8, 1);       // se borra
        job("DONE", 1, 2);       // se queda: reciente
        job("FAILED", 31, 3);    // se borra
        job("FAILED", 10, 4);    // se queda: los fallidos se guardan 30 dias
        job("PENDING", 100, 5);  // se queda: todavia no corrio
        job("RUNNING", 100, 6);  // se queda: en curso

        int deleted = maintenance.cleanUpOldJobs();

        assertThat(deleted).isEqualTo(2);
        assertThat(jdbc.queryForList("SELECT subject_id FROM sync_job ORDER BY subject_id", Long.class))
                .isEqualTo(List.of(2L, 4L, 5L, 6L));
    }

    @Test
    void popularityCountsOwnersAfterARefresh() {
        long[] ug = userAndGame();
        long other = createUser("otro");
        jdbc.update("INSERT INTO library_entry (user_id, game_id) VALUES (?, ?), (?, ?)", ug[0], ug[1], other, ug[1]);

        maintenance.refreshPopularity();

        assertThat(jdbc.queryForObject("SELECT owners FROM game_popularity WHERE game_id = ?", Integer.class, ug[1])).isEqualTo(2);
    }

    @Test
    void cleanUpWithNothingToDoDeletesNothing() {
        job("DONE", 1, 1);

        assertThat(maintenance.cleanUpOldJobs()).isZero();
    }
}
