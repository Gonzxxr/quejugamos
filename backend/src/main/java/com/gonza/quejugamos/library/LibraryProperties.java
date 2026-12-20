package com.gonza.quejugamos.library;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param syncCooldown          tiempo minimo entre dos sincronizaciones pedidas por el usuario
 * @param privateRetryCooldown  tiempo minimo entre dos intentos cuando el ultimo encontro el perfil privado: corto,
 *                              para que pueda ponerlo publico y reintentar, pero sin spamear a Steam
 */
@ConfigurationProperties(prefix = "quejugamos.library")
public record LibraryProperties(Duration syncCooldown, Duration privateRetryCooldown) {
}
