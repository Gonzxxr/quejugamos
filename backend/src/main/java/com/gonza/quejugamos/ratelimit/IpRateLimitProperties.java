package com.gonza.quejugamos.ratelimit;

import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limite de pedidos por IP (D-35).
 *
 * @param enabled      apagado, el filtro deja pasar todo
 * @param defaultLimit para lo que no cae en ninguna regla
 * @param rules        por nombre (va en la clave de Redis); un pedido usa la primera regla cuyo camino coincide
 * @param exclude      caminos que nunca se limitan ni se cuentan (la salud)
 */
@ConfigurationProperties(prefix = "quejugamos.ip-rate-limit")
public record IpRateLimitProperties(
        @DefaultValue("true") boolean enabled, Limit defaultLimit, Map<String, Rule> rules, List<String> exclude) {

    /** @param capacity rafaga maxima; @param perMinute cuantos se reponen por minuto */
    public record Limit(int capacity, int perMinute) {
    }

    /** @param paths patrones de Spring ({@code /unirme/**}, {@code /api/v1/rooms/*}/recommendations) */
    public record Rule(List<String> paths, int capacity, int perMinute) {
    }

    public IpRateLimitProperties {
        defaultLimit = defaultLimit == null ? new Limit(300, 300) : defaultLimit;
        rules = rules == null ? Map.of() : rules;
        exclude = exclude == null ? List.of() : exclude;
    }
}
