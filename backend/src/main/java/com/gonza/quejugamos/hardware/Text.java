package com.gonza.quejugamos.hardware;

import java.util.Locale;

/** Normalizacion comun de los textos de hardware (requisitos de la tienda o lo que informa la PC). */
final class Text {

    private Text() {
    }

    static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.toLowerCase(Locale.ROOT)
                .replace("®", " ").replace("™", " ").replace("©", " ")
                .replaceAll("\\((r|tm|c)\\)", " ")
                .replaceAll("[-_]", " ")
                .replaceAll("\\s+", " ")
                .strip();
    }
}
