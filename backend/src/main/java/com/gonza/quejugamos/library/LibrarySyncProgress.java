package com.gonza.quejugamos.library;

/**
 * Como viene la sincronizacion de alguien (D-48).
 *
 * @param ahead cuantas bibliotecas salen antes que la suya; 0 si no esta esperando
 */
public record LibrarySyncProgress(State state, int ahead) {

    public enum State {
        /** No hay nada en curso. */
        IDLE,
        QUEUED,
        RUNNING,
        /** El ultimo intento se rindio: hay que volver a pedirla. */
        FAILED
    }
}
