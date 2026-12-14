package com.gonza.quejugamos.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.support.CatalogSeeder;
import com.gonza.quejugamos.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("worker")
class FollowUpSyncSchedulerTest extends IntegrationTestBase {

    @Autowired
    FollowUpSyncScheduler scheduler;

    @Test
    void syncsWhoOpenedAGameOnceAndDoesNotQueueItTwice() {
        long user = createUser("Gonza");
        long account = createSteamAccount(user, "76561198000000001");
        long game = new CatalogSeeder(jdbc).game("Brotato", false, "coop", "Action");
        long rec = jdbc.queryForObject("INSERT INTO recommendation (requested_by, mode) VALUES (?, 'SOLO') RETURNING id", Long.class, user);
        jdbc.update("INSERT INTO game_acceptance (recommendation_id, game_id, user_id, kind) VALUES (?, ?, ?, 'OPENED')", rec, game, user);

        assertThat(scheduler.run()).isEqualTo(1);
        assertThat(scheduler.run()).isZero();
        assertThat(jdbc.queryForObject("SELECT subject_id FROM sync_job WHERE type = 'LIBRARY_SYNC'", Long.class)).isEqualTo(account);
    }
}
