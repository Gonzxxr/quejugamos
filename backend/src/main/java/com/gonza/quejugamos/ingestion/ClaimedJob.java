package com.gonza.quejugamos.ingestion;

/** Un trabajo que un worker acaba de tomar. {@code attempts} ya incluye este intento. */
public record ClaimedJob(long id, String type, long subjectId, int attempts) {
}
