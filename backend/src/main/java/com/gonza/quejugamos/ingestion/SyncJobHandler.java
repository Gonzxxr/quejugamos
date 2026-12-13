package com.gonza.quejugamos.ingestion;

/** Sabe ejecutar un tipo de trabajo de la cola. */
public interface SyncJobHandler {

    SyncJobType type();

    /**
     * @throws RateLimitedException si no hay cupo para el proveedor ahora
     * @throws ExternalApiException si el proveedor falla
     */
    void handle(ClaimedJob job);
}
