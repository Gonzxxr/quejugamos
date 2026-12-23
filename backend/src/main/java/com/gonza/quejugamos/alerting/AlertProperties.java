package com.gonza.quejugamos.alerting;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Avisos al celular de quien mantiene la app (D-44).
 *
 * @param ntfyTopic canal de ntfy; vacio = avisos apagados. Quien lo conoce puede leerlos: es un secreto
 * @param libraryWait cuanto puede esperar una biblioteca antes de avisar
 * @param backupMarker archivo que toca el backup cuando llega a Drive; vacio = no se controla
 * @param aliveTtl cuanto vale la senal de vida que deja cada revision
 */
@ConfigurationProperties(prefix = "quejugamos.alerts")
public record AlertProperties(
        String ntfyUrl,
        String ntfyTopic,
        Duration libraryWait,
        String backupMarker,
        Duration backupMaxAge,
        Duration aliveTtl) {
}
