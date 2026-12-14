package com.gonza.quejugamos.catalog;

import java.util.Map;

/**
 * Tags de la comunidad de un juego con sus votos, mas resenas y duenos.
 *
 * @param tags tag a cantidad de votos, en el orden de la fuente (de mas a menos votado)
 */
public record GameTags(Map<String, Integer> tags, int positiveReviews, int negativeReviews, long ownersEstimate) {

    public GameTags {
        tags = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(tags));
    }
}
