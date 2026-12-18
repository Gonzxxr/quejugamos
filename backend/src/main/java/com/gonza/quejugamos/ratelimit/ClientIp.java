package com.gonza.quejugamos.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;

/**
 * La IP de quien hace el pedido (D-35). Todo lo que viene por Tailscale Funnel llega desde 127.0.0.1 y Funnel
 * agrega la IP real al final de {@code X-Forwarded-For} (verificado el 17 dic 2026). Se toma la ultima, que es la
 * que puso Funnel: lo que haya antes lo pudo escribir el cliente. Si el pedido no viene del proxy local, la
 * cabecera no se cree.
 */
public final class ClientIp {

    private static final Set<String> LOOPBACK = Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1");

    private ClientIp() {
    }

    public static String of(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        if (!LOOPBACK.contains(remote)) {
            return remote;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null) {
            return remote;
        }
        String[] parts = forwarded.split(",");
        for (int i = parts.length - 1; i >= 0; i--) {
            String ip = parts[i].trim();
            if (!ip.isEmpty()) {
                return ip;
            }
        }
        return remote;
    }
}
