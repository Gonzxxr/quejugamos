package com.gonza.quejugamos.ingestion;

import java.time.Duration;

/** Cuantas veces se intenta un trabajo y cuanto se espera, como mucho, entre un intento y el siguiente. */
public record RetryPolicy(int maxAttempts, Duration maxDelay) {

    static final Duration DEFAULT_MAX_DELAY = Duration.ofHours(6);

    public static RetryPolicy attempts(int maxAttempts) {
        return new RetryPolicy(maxAttempts, DEFAULT_MAX_DELAY);
    }
}
