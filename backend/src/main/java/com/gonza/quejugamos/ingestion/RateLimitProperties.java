package com.gonza.quejugamos.ingestion;

import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Limites por proveedor (clave en minuscula, por ejemplo "steam").
 *
 * @param providers capacidad maxima del balde y tokens que se reponen por segundo
 */
@ConfigurationProperties(prefix = "quejugamos.rate-limits")
public record RateLimitProperties(Map<String, Limit> providers) {

    public record Limit(int capacity, double refillPerSecond) {
    }

    public Limit forProvider(String provider) {
        Limit limit = providers == null ? null : providers.get(provider.toLowerCase());
        if (limit == null) {
            throw new IllegalStateException("No hay limite de pedidos configurado para " + provider);
        }
        return limit;
    }
}
