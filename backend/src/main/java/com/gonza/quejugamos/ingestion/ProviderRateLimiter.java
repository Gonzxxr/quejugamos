package com.gonza.quejugamos.ingestion;

/** Controla cuantos pedidos por segundo se le hacen a cada proveedor, compartido entre todos los workers. */
public interface ProviderRateLimiter {

    /** Intenta tomar un cupo. {@code true} si se puede llamar al proveedor ahora. */
    boolean tryAcquire(String provider);
}
