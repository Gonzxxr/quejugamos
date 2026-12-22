package com.gonza.quejugamos.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.ingestion.SyncJobQueue;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class CatalogEnrichmentPlannerTest extends IntegrationTestBase {

    @Autowired
    CatalogEnrichmentPlanner planner;

    @Autowired
    SyncJobQueue queue;

    private long game(String status, Integer enrichedDaysAgo) {
        long id = jdbc.queryForObject("INSERT INTO game (name) VALUES ('g') RETURNING id", Long.class);
        jdbc.update("UPDATE game SET enrichment_status = ?, enriched_at = CASE WHEN ?::int IS NULL THEN NULL "
                + "ELSE now() - make_interval(days => ?::int) END WHERE id = ?", status, enrichedDaysAgo, enrichedDaysAgo, id);
        return id;
    }

    private List<Long> queuedGames() {
        return jdbc.queryForList("SELECT subject_id FROM sync_job WHERE type = 'CATALOG_ENRICH' ORDER BY subject_id", Long.class);
    }

    @Test
    void aGameNeverEnrichedIsQueued() {
        long id = game("PENDING", null);

        int created = planner.enqueueNeeded(List.of(id), SyncJobQueue.PRIORITY_CATALOG_FOR_USER);

        // Un trabajo para la ficha de la tienda y otro para los tags.
        assertThat(created).isEqualTo(2);
        assertThat(queuedGames()).containsExactly(id);
        assertThat(jdbc.queryForList("SELECT type FROM sync_job ORDER BY type", String.class))
                .containsExactly("CATALOG_ENRICH", "GAME_TAGS");
        assertThat(jdbc.queryForObject("SELECT DISTINCT priority FROM sync_job", Integer.class)).isEqualTo(3);
    }

    @Test
    void tagsFollowTheirOwnSchedule() {
        long fresh = game("ENRICHED", 1);
        long staleTags = game("ENRICHED", 1);
        jdbc.update("UPDATE game SET tags_status = 'DONE', tags_at = now() WHERE id = ?", fresh);
        jdbc.update("UPDATE game SET tags_status = 'DONE', tags_at = now() - interval '31 days' WHERE id = ?", staleTags);

        planner.enqueueNeeded(List.of(fresh, staleTags), 3);

        assertThat(jdbc.queryForList("SELECT type || ':' || subject_id FROM sync_job", String.class))
                .containsExactly("GAME_TAGS:" + staleTags);
    }

    @Test
    void aFreshFichaIsNotQueuedButAnOldOneIs() {
        long fresh = game("ENRICHED", 29);
        long old = game("ENRICHED", 31);

        planner.enqueueNeeded(List.of(fresh, old), 3);

        assertThat(queuedGames()).containsExactly(old);
    }

    @Test
    void anUnavailableGameIsRetriedAfterAWeekNotBefore() {
        long recent = game("UNAVAILABLE", 3);
        long stale = game("UNAVAILABLE", 8);

        planner.enqueueNeeded(List.of(recent, stale), 3);

        assertThat(queuedGames()).containsExactly(stale);
    }

    @Test
    void doesNotQueueTheSameGameTwice() {
        long id = game("PENDING", null);

        assertThat(planner.enqueueNeeded(List.of(id), 3)).isEqualTo(2);
        assertThat(planner.enqueueNeeded(List.of(id), 3)).isZero();

        assertThat(queuedGames()).hasSize(1);
    }

    @Test
    void ignoresAnEmptyListAndUnknownIds() {
        assertThat(planner.enqueueNeeded(List.of(), 3)).isZero();
        assertThat(planner.enqueueNeeded(List.of(99999L), 3)).isZero();
    }

    @Test
    void handlesMoreIdsThanOneBatch() {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 2500; i++) {
            ids.add(game("PENDING", null));
        }

        assertThat(planner.enqueueNeeded(ids, 6)).isEqualTo(2 * 2500);
    }

    @Test
    void mostOwnedGamesComeFirstAndTheLimitIsRespected() {
        long popular = game("PENDING", null);
        long medium = game("PENDING", null);
        long unowned = game("PENDING", null);
        long u1 = createUser("a");
        long u2 = createUser("b");
        long u3 = createUser("c");
        for (long u : new long[] {u1, u2, u3}) {
            jdbc.update("INSERT INTO library_entry (user_id, game_id) VALUES (?, ?)", u, popular);
        }
        jdbc.update("INSERT INTO library_entry (user_id, game_id) VALUES (?, ?)", u1, medium);
        jdbc.execute("REFRESH MATERIALIZED VIEW game_popularity");

        int created = planner.enqueueMostOwned(2, SyncJobQueue.PRIORITY_CATALOG_SWEEP);

        assertThat(created).isEqualTo(2 * 2);
        assertThat(queuedGames()).containsExactlyInAnyOrder(popular, medium).doesNotContain(unowned);
        assertThat(jdbc.queryForObject("SELECT DISTINCT priority FROM sync_job", Integer.class)).isEqualTo(6);
    }

    @Test
    void theSweepSkipsGamesThatDoNotNeedItOrAreAlreadyQueued() {
        long done = game("ENRICHED", 1);
        long queued = game("PENDING", null);
        long needed = game("PENDING", null);
        planner.enqueueNeeded(List.of(queued), 3);

        int created = planner.enqueueMostOwned(10, 6);

        // Ficha: solo "needed" (la de "queued" ya estaba). Tags: "needed" y "done" (su ficha esta al dia,
        // pero los tags nunca se pidieron).
        assertThat(created).isEqualTo(3);
        assertThat(queuedGames()).containsExactlyInAnyOrder(queued, needed).doesNotContain(done);
    }

    @Test
    void aGameAskedForByMoreUsersIsClaimedFirstEvenIfItArrivedLater() {
        long rare = game("PENDING", null);
        long common = game("PENDING", null);
        planner.enqueueNeeded(List.of(rare), SyncJobQueue.PRIORITY_CATALOG_FOR_USER);
        for (int user = 0; user < 3; user++) {
            planner.enqueueNeeded(List.of(common), SyncJobQueue.PRIORITY_CATALOG_FOR_USER);
        }

        assertThat(jdbc.queryForObject("SELECT demand FROM sync_job WHERE type = 'CATALOG_ENRICH' AND subject_id = ?",
                Integer.class, common)).isEqualTo(3);
        assertThat(queue.claimNext("w", java.time.Duration.ofMinutes(1)).orElseThrow().subjectId()).isEqualTo(common);
    }

    @Test
    void priorityStillBeatsDemand() {
        long popular = game("PENDING", null);
        long neededNow = game("PENDING", null);
        for (int user = 0; user < 5; user++) {
            planner.enqueueNeeded(List.of(popular), SyncJobQueue.PRIORITY_CATALOG_FOR_USER);
        }
        queue.enqueue(com.gonza.quejugamos.ingestion.SyncJobType.LIBRARY_SYNC, 42, SyncJobQueue.PRIORITY_INTERACTIVE);
        planner.enqueueNeeded(List.of(neededNow), SyncJobQueue.PRIORITY_INTERACTIVE);

        assertThat(queue.claimNext("w", java.time.Duration.ofMinutes(1)).orElseThrow().type()).isEqualTo("LIBRARY_SYNC");
        assertThat(queue.claimNext("w", java.time.Duration.ofMinutes(1)).orElseThrow().subjectId()).isEqualTo(neededNow);
    }

    @Test
    void aGameQueuedByTheSweepMovesUpWhenAUserNeedsIt() {
        long id = game("PENDING", null);
        planner.enqueueMostOwned(10, SyncJobQueue.PRIORITY_CATALOG_SWEEP);

        assertThat(planner.enqueueNeeded(List.of(id), SyncJobQueue.PRIORITY_CATALOG_FOR_USER)).isZero();

        assertThat(jdbc.queryForList("SELECT DISTINCT priority FROM sync_job", Integer.class))
                .containsExactly(SyncJobQueue.PRIORITY_CATALOG_FOR_USER);
    }
}
