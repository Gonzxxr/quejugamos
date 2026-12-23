package com.gonza.quejugamos.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gonza.quejugamos.ingestion.ExternalApiException;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExternalCallsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    @BeforeEach
    void connect() {
        Metrics.addRegistry(registry);
    }

    @AfterEach
    void disconnect() {
        Metrics.removeRegistry(registry);
    }

    private long count(String operation, String outcome) {
        Timer timer = registry.find(ExternalCalls.NAME)
                .tags("provider", "prueba", "operation", operation, "outcome", outcome).timer();
        return timer == null ? 0 : timer.count();
    }

    @Test
    void returnsTheResultAndCountsItAsOk() {
        assertThat(ExternalCalls.timed("prueba", "bien", () -> 42)).isEqualTo(42);

        assertThat(count("bien", "ok")).isEqualTo(1);
    }

    @Test
    void tellsRetryableFailuresFromFinalOnesAndRethrowsThem() {
        var retryable = new ExternalApiException("caida", true);
        var rejected = new ExternalApiException("clave invalida", false);

        assertThatThrownBy(() -> ExternalCalls.timed("prueba", "mal", () -> { throw retryable; })).isSameAs(retryable);
        assertThatThrownBy(() -> ExternalCalls.timed("prueba", "mal", () -> { throw rejected; })).isSameAs(rejected);
        assertThatThrownBy(() -> ExternalCalls.timed("prueba", "mal", () -> { throw new IllegalStateException(); }))
                .isInstanceOf(IllegalStateException.class);

        assertThat(count("mal", "retryable")).isEqualTo(1);
        assertThat(count("mal", "error")).isEqualTo(2);
        assertThat(count("mal", "ok")).isZero();
    }
}
