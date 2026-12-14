package com.gonza.quejugamos.ingestion.steam;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Tienda de Steam (appdetails). No requiere key. El idioma es ingles a proposito: asi los textos
 * (descripciones, generos) son homogeneos para el analisis; la interfaz se traduce aparte.
 */
@ConfigurationProperties(prefix = "quejugamos.steam-store")
public record SteamStoreProperties(String baseUrl, String language, Duration connectTimeout, Duration readTimeout) {
}
