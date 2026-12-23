package com.gonza.quejugamos.ingestion;

/** Sabe ejecutar un tipo de trabajo de la cola. */
public interface SyncJobHandler {

    SyncJobType type();

    /** Como reintentar este tipo de trabajo. Por defecto, lo configurado para todos. */
    default RetryPolicy retryPolicy(RetryPolicy configured) {
        return configured;
    }

    /**
     * @throws RateLimitedException si no hay cupo para el proveedor ahora
     * @throws ExternalApiException si el proveedor falla
     */
    void handle(ClaimedJob job);
}
