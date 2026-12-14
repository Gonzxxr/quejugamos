package com.gonza.quejugamos.ingestion.steamspy;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * SteamSpy (no oficial). Pide como maximo 1 pedido por segundo y 1 por minuto para los listados "all";
 * los datos se actualizan una vez por dia. Revisar sus condiciones antes de cobrar por la app.
 */
@ConfigurationProperties(prefix = "quejugamos.steamspy")
public record SteamSpyProperties(String baseUrl, Duration connectTimeout, Duration readTimeout) {
}
