package com.gonza.quejugamos.embeddings;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * El texto que representa a un juego ante el modelo. Primero lo mas informativo y corto (nombre, generos y tags),
 * porque si el texto se pasa del limite lo que se corta es el final de la descripcion.
 */
public final class GameText {

    /** Con esto alcanza para el sentido de la descripcion; el resto suele ser lista de funciones y novedades. */
    static final int MAX_DESCRIPTION_CHARS = 1200;

    private GameText() {
    }

    public static String of(String name, List<String> genres, List<String> tags, String shortDescription, String description) {
        StringBuilder sb = new StringBuilder(name).append('.');
        if (!genres.isEmpty()) {
            sb.append(" Genres: ").append(String.join(", ", genres)).append('.');
        }
        if (!tags.isEmpty()) {
            sb.append(" Tags: ").append(String.join(", ", tags)).append('.');
        }
        String body = blank(shortDescription) ? description : shortDescription;
        if (!blank(body)) {
            String flat = body.replaceAll("\\s+", " ").strip();
            sb.append(' ').append(flat, 0, Math.min(flat.length(), MAX_DESCRIPTION_CHARS));
        }
        return sb.toString();
    }

    /** Huella del texto y del modelo con que se calculo el vector: si cambia cualquiera de los dos, hay que rehacerlo. */
    public static String hash(String model, String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest((model + "\n" + text).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
