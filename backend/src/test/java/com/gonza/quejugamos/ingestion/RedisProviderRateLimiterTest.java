package com.gonza.quejugamos.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gonza.quejugamos.support.IntegrationTestBase;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RedisProviderRateLimiterTest extends IntegrationTestBase {

    private RedisProviderRateLimiter limiter(int capacity, double refillPerSecond) {
        return new RedisProviderRateLimiter(
                redis, new RateLimitProperties(Map.of("steam", new RateLimitProperties.Limit(capacity, refillPerSecond))));
    }

    @Test
    void allowsUpToCapacityThenDenies() {
        RedisProviderRateLimiter limiter = limiter(3, 0.001);

        assertThat(limiter.tryAcquire("STEAM")).isTrue();
        assertThat(limiter.tryAcquire("STEAM")).isTrue();
        assertThat(limiter.tryAcquire("STEAM")).isTrue();
        assertThat(limiter.tryAcquire("STEAM")).isFalse();
    }

    @Test
    void refillsOverTime() throws Exception {
        RedisProviderRateLimiter limiter = limiter(1, 20);

        assertThat(limiter.tryAcquire("STEAM")).isTrue();
        assertThat(limiter.tryAcquire("STEAM")).isFalse();

        Thread.sleep(150);

        assertThat(limiter.tryAcquire("STEAM")).isTrue();
    }

    @Test
    void neverExceedsCapacityEvenAfterALongIdlePeriod() throws Exception {
        // Reponer 20/s durante 500 ms daria 10 tokens, pero el balde solo guarda 2.
        RedisProviderRateLimiter limiter = limiter(2, 20);

        limiter.tryAcquire("STEAM");
        Thread.sleep(500);

        assertThat(limiter.tryAcquire("STEAM")).isTrue();
        assertThat(limiter.tryAcquire("STEAM")).isTrue();
        assertThat(limiter.tryAcquire("STEAM")).isFalse();
    }

    @Test
    void concurrentCallersShareTheSameBudget() throws Exception {
        RedisProviderRateLimiter limiter = limiter(5, 0.001);
        java.util.concurrent.atomic.AtomicInteger granted = new java.util.concurrent.atomic.AtomicInteger();

        Thread[] threads = new Thread[10];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = new Thread(() -> {
                for (int j = 0; j < 5; j++) {
                    if (limiter.tryAcquire("STEAM")) {
                        granted.incrementAndGet();
                    }
                }
            });
            threads[i].start();
        }
        for (Thread t : threads) {
            t.join();
        }

        assertThat(granted.get()).isEqualTo(5);
    }

    @Test
    void unknownProviderFailsLoudlyInsteadOfAllowingEverything() {
        RedisProviderRateLimiter limiter = limiter(1, 1);

        assertThatThrownBy(() -> limiter.tryAcquire("EPIC")).isInstanceOf(IllegalStateException.class);
    }
}
