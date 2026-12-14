package com.gonza.quejugamos.recommendation;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Parametros del empuje colaborativo (D-20). Se ajustan en application.yml sin tocar codigo.
 *
 * @param minPeople     personas distintas con gustos parecidos que tienen que haberlo amado (Gonza: 3 para empezar)
 * @param minSimilarity desde cuanto (0 a 1) dos perfiles cuentan como parecidos
 * @param maxBoost      lo maximo que suma al puntaje (0 a 1)
 * @param maxSuccesses  cuantos exitos recientes se miran por pedido (para que no crezca sin limite)
 */
@ConfigurationProperties(prefix = "quejugamos.recommendation.social-proof")
public record SocialProofProperties(Integer minPeople, Double minSimilarity, Double maxBoost, Integer maxSuccesses) {

    public SocialProof.Settings settings() {
        SocialProof.Settings d = SocialProof.Settings.DEFAULT;
        return new SocialProof.Settings(minPeople == null ? d.minPeople() : minPeople,
                minSimilarity == null ? d.minSimilarity() : minSimilarity, maxBoost == null ? d.maxBoost() : maxBoost);
    }

    public int successesLimit() {
        return maxSuccesses == null ? 500 : maxSuccesses;
    }
}
