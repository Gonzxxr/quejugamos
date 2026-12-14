package com.gonza.quejugamos.ingestion;

public enum SyncJobType {
    /** Sincronizar la biblioteca de una cuenta vinculada (subject_id = linked_account.id). */
    LIBRARY_SYNC,
    /** Traer la ficha de un juego de la tienda (subject_id = game.id). */
    CATALOG_ENRICH
}
