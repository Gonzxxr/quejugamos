package com.gonza.quejugamos.ratelimit;

/** Un balde de fichas por clave: se llena hasta {@code capacity} y repone {@code refillPerSecond} por segundo. */
public interface TokenBucket {

    /** @param retryAfterMillis si no hay ficha, cuánto falta para la próxima (0 si pasó) */
    record Decision(boolean allowed, long retryAfterMillis) {
        public static final Decision ALLOWED = new Decision(true, 0);
    }

    Decision tryAcquire(String key, int capacity, double refillPerSecond);
}
