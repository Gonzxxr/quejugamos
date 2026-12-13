package com.gonza.quejugamos.ingestion;

import com.gonza.quejugamos.common.DomainException;
import java.time.Duration;

/** No hay cupo para llamar al proveedor ahora. No es un error: el trabajo se reprograma sin gastar un intento. */
public class RateLimitedException extends DomainException {

    private final Duration retryAfter;

    public RateLimitedException(String provider, Duration retryAfter) {
        super("Sin cupo para " + provider);
        this.retryAfter = retryAfter;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
