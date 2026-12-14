package com.gonza.quejugamos.ingestion.steam;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Tienda de Steam (appdetails). No requiere key. El idioma es ingles a proposito: asi los textos
 * (descripciones, generos) son homogeneos para el analisis; la interfaz se traduce aparte. {@code country}
 * define la region de precios ("ar": Steam cobra en USD en Argentina).
 */
@ConfigurationProperties(prefix = "quejugamos.steam-store")
public record SteamStoreProperties(
        String baseUrl, String language, String country, Duration connectTimeout, Duration readTimeout) {
}
