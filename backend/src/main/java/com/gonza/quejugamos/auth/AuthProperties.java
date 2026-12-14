package com.gonza.quejugamos.auth;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuracion del login. {@code jwtSecret} viene de la variable de entorno JWT_SECRET;
 * toString la oculta para que nunca termine en un log.
 */
@ConfigurationProperties(prefix = "quejugamos.auth")
public record AuthProperties(
        String publicBaseUrl,
        String jwtSecret,
        Duration accessTtl,
        Duration refreshTtl,
        Duration codeTtl,
        Duration syncCooldown,
        String steamOpenidUrl,
        List<String> allowedRedirectUris) {

    public AuthProperties {
        allowedRedirectUris = allowedRedirectUris == null ? List.of() : List.copyOf(allowedRedirectUris);
    }

    @Override
    public String toString() {
        return "AuthProperties[publicBaseUrl=" + publicBaseUrl + ", jwtSecret=<oculto>]";
    }
}
