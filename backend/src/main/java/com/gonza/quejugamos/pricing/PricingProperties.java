package com.gonza.quejugamos.pricing;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param region     region de precios (codigo de pais, por ahora una sola: AR)
 * @param dolarApiUrl base de dolarapi.com, de donde sale la cotizacion oficial
 */
@ConfigurationProperties(prefix = "quejugamos.pricing")
public record PricingProperties(String region, String dolarApiUrl, int refreshMaxGames) {
}
