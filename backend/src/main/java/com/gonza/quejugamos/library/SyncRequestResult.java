package com.gonza.quejugamos.library;

import java.time.Instant;

/**
 * Resultado de pedir una sincronizacion.
 *
 * @param status     que paso con el pedido
 * @param nextSyncAt cuando se vuelve a poder pedir (solo si el estado es COOLDOWN)
 */
public record SyncRequestResult(Status status, Instant nextSyncAt) {

    public enum Status {
        /** Se encolo un trabajo nuevo. */
        QUEUED,
        /** Ya habia uno pendiente o en curso. */
        ALREADY_QUEUED,
        /** Se sincronizo hace poco; hay que esperar. */
        COOLDOWN
    }
}
