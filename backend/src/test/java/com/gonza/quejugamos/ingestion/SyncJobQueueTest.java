package com.gonza.quejugamos.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.support.IntegrationTestBase;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class SyncJobQueueTest extends IntegrationTestBase {

    private static final Duration LOCK = Duration.ofMinutes(5);

    @Autowired
    SyncJobQueue queue;

    @Test
    void enqueueIgnoresADuplicateWhileTheFirstIsStillActive() {
        assertThat(queue.enqueue(SyncJobType.LIBRARY_SYNC, 7, 5)).isTrue();
        assertThat(queue.enqueue(SyncJobType.LIBRARY_SYNC, 7, 5)).isFalse();
        assertThat(queue.enqueue(SyncJobType.LIBRARY_SYNC, 8, 5)).isTrue();

        assertThat(count("PENDING")).isEqualTo(2);
    }

    @Test
    void askingAgainWithMoreUrgencyMovesTheWaitingJobForward() {
        queue.enqueue(SyncJobType.LIBRARY_SYNC, 7, SyncJobQueue.PRIORITY_BACKGROUND);
        queue.enqueue(SyncJobType.LIBRARY_SYNC, 8, SyncJobQueue.PRIORITY_BACKGROUND);

        assertThat(queue.enqueue(SyncJobType.LIBRARY_SYNC, 8, SyncJobQueue.PRIORITY_INTERACTIVE)).isFalse();
        // Y pedirlo con menos urgencia no lo atrasa.
        queue.enqueue(SyncJobType.LIBRARY_SYNC, 8, SyncJobQueue.PRIORITY_BACKGROUND);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM sync_job", Integer.class)).isEqualTo(2);
        assertThat(queue.claimNext("w", java.time.Duration.ofMinutes(1)).orElseThrow().subjectId()).isEqualTo(8);
    }

    @Test
    void canEnqueueAgainOnceThePreviousJobIsDone() {
        queue.enqueue(SyncJobType.LIBRARY_SYNC, 7, 5);
        ClaimedJob job = queue.claimNext("w1", LOCK).orElseThrow();
        queue.complete(job.id());

        assertThat(queue.enqueue(SyncJobType.LIBRARY_SYNC, 7, 5)).isTrue();
    }

    @Test
    void claimsHigherPriorityFirstThenOldest() {
        queue.enqueue(SyncJobType.LIBRARY_SYNC, 1, SyncJobQueue.PRIORITY_BACKGROUND);
        queue.enqueue(SyncJobType.LIBRARY_SYNC, 2, SyncJobQueue.PRIORITY_INTERACTIVE);
        queue.enqueue(SyncJobType.LIBRARY_SYNC, 3, SyncJobQueue.PRIORITY_BACKGROUND);

        assertThat(queue.claimNext("w", LOCK).orElseThrow().subjectId()).isEqualTo(2);
        assertThat(queue.claimNext("w", LOCK).orElseThrow().subjectId()).isEqualTo(1);
        assertThat(queue.claimNext("w", LOCK).orElseThrow().subjectId()).isEqualTo(3);
        assertThat(queue.claimNext("w", LOCK)).isEmpty();
    }

    @Test
    void claimCountsTheAttemptAndMarksTheJobRunning() {
        queue.enqueue(SyncJobType.LIBRARY_SYNC, 1, 5);

        ClaimedJob job = queue.claimNext("w1", LOCK).orElseThrow();

        assertThat(job.attempts()).isEqualTo(1);
        assertThat(job.type()).isEqualTo("LIBRARY_SYNC");
        assertThat(count("RUNNING")).isEqualTo(1);
    }

    @Test
    void doesNotClaimAJobScheduledForTheFuture() {
        queue.enqueue(SyncJobType.LIBRARY_SYNC, 1, 5);
        jdbc.update("UPDATE sync_job SET run_after = now() + interval '1 hour'");

        assertThat(queue.claimNext("w", LOCK)).isEmpty();
    }

    @Test
    void aJobWhoseWorkerDiedIsClaimedAgainOnceTheLockExpires() {
        queue.enqueue(SyncJobType.LIBRARY_SYNC, 1, 5);
        queue.claimNext("dead-worker", LOCK).orElseThrow();

        // Todavia bloqueado: nadie mas lo puede tomar.
        assertThat(queue.claimNext("w2", LOCK)).isEmpty();

        jdbc.update("UPDATE sync_job SET locked_until = now() - interval '1 second'");
        Optional<ClaimedJob> reclaimed = queue.claimNext("w2", LOCK);

        assertThat(reclaimed).isPresent();
        assertThat(reclaimed.get().attempts()).isEqualTo(2);
    }

    @Test
    void failReschedulesWithExponentialBackoff() {
        queue.enqueue(SyncJobType.LIBRARY_SYNC, 1, 5);
        ClaimedJob first = queue.claimNext("w", LOCK).orElseThrow();
        queue.fail(first, "boom", RetryPolicy.attempts(5));

        assertThat(count("PENDING")).isEqualTo(1);
        assertThat(delaySeconds()).isBetween(25L, 35L);
        assertThat(lastError()).isEqualTo("boom");

        jdbc.update("UPDATE sync_job SET run_after = now()");
        ClaimedJob second = queue.claimNext("w", LOCK).orElseThrow();
        queue.fail(second, "boom", RetryPolicy.attempts(5));

        assertThat(delaySeconds()).isBetween(55L, 65L);
    }

    @Test
    void failBecomesPermanentWhenAttemptsAreExhausted() {
        queue.enqueue(SyncJobType.LIBRARY_SYNC, 1, 5);
        ClaimedJob job = queue.claimNext("w", LOCK).orElseThrow();

        queue.fail(job, "boom", RetryPolicy.attempts(1));

        assertThat(count("FAILED")).isEqualTo(1);
        assertThat(queue.claimNext("w", LOCK)).isEmpty();
    }

    @Test
    void rescheduleDoesNotConsumeAnAttempt() {
        queue.enqueue(SyncJobType.LIBRARY_SYNC, 1, 5);
        ClaimedJob job = queue.claimNext("w", LOCK).orElseThrow();

        queue.reschedule(job, Duration.ofSeconds(10));

        assertThat(count("PENDING")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT attempts FROM sync_job", Integer.class)).isZero();
        assertThat(delaySeconds()).isBetween(5L, 15L);
    }

    @Test
    void concurrentWorkersNeverGetTheSameJob() throws Exception {
        int jobs = 60;
        for (int i = 0; i < jobs; i++) {
            queue.enqueue(SyncJobType.LIBRARY_SYNC, i, 5);
        }

        int workers = 8;
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<List<Long>>> futures = new ArrayList<>();
        for (int w = 0; w < workers; w++) {
            String id = "worker-" + w;
            Callable<List<Long>> task = () -> {
                start.await();
                List<Long> mine = new ArrayList<>();
                Optional<ClaimedJob> job;
                while ((job = queue.claimNext(id, LOCK)).isPresent()) {
                    mine.add(job.get().id());
                }
                return mine;
            };
            futures.add(pool.submit(task));
        }
        start.countDown();

        List<Long> all = new ArrayList<>();
        for (Future<List<Long>> f : futures) {
            all.addAll(f.get());
        }
        pool.shutdown();

        assertThat(all).hasSize(jobs);
        assertThat(all).doesNotHaveDuplicates();
        assertThat(Collections.max(all)).isLessThanOrEqualTo(jobs);
    }

    private int count(String status) {
        return jdbc.queryForObject("SELECT count(*) FROM sync_job WHERE status = ?", Integer.class, status);
    }

    private long delaySeconds() {
        return jdbc.queryForObject(
                "SELECT round(extract(epoch FROM run_after - now()))::bigint FROM sync_job", Long.class);
    }

    private String lastError() {
        return jdbc.queryForObject("SELECT last_error FROM sync_job", String.class);
    }
}
