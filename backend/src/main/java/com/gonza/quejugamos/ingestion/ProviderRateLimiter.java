package com.gonza.quejugamos.ingestion;

import java.time.Duration;

/** Controla cuantos pedidos por segundo se le hacen a cada proveedor, compartido entre todos los workers. */
public interface ProviderRateLimiter {

    /** Espera antes de reintentar cuando no hubo cupo. */
    Duration NO_QUOTA_DELAY = Duration.ofSeconds(2);

    /** Intenta tomar un cupo. {@code true} si se puede llamar al proveedor ahora. */
    boolean tryAcquire(String provider);

    /** Toma un cupo o devuelve el trabajo a la cola por un rato, sin contarlo como intento. */
    static void acquireOrRetry(ProviderRateLimiter limiter, String provider) {
        if (!limiter.tryAcquire(provider)) {
            throw new RateLimitedException(provider, NO_QUOTA_DELAY);
        }
    }
}
