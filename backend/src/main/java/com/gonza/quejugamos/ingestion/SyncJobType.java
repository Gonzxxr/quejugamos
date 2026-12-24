package com.gonza.quejugamos.ingestion;

public enum SyncJobType {
    /** Sincronizar la biblioteca de una cuenta vinculada (subject_id = linked_account.id). */
    LIBRARY_SYNC,
    /** Traer nombre y avatar de una cuenta vinculada (subject_id = linked_account.id). */
    PROFILE_SYNC,
    /** Traer los amigos de una cuenta vinculada (subject_id = linked_account.id). */
    FRIENDS_SYNC,
    /** Traer la ficha de un juego de la tienda (subject_id = game.id). */
    CATALOG_ENRICH,
    /** Cargar una pagina del listado de juegos populares (subject_id = numero de pagina). */
    CATALOG_SEED,
    /** Traer tags de la comunidad y resenas de un juego (subject_id = game.id). */
    GAME_TAGS
}
