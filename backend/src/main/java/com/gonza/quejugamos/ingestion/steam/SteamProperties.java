package com.gonza.quejugamos.ingestion.steam;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuracion del cliente de Steam. La key viene de la variable de entorno STEAM_API_KEY.
 * Se redefine toString para que la key nunca termine en un log.
 */
@ConfigurationProperties(prefix = "quejugamos.steam")
public record SteamProperties(String apiKey, String baseUrl, Duration connectTimeout, Duration readTimeout) {

    @Override
    public String toString() {
        return "SteamProperties[baseUrl=" + baseUrl + ", apiKey=" + (apiKey == null || apiKey.isBlank() ? "<vacia>" : "<oculta>") + "]";
    }
}
