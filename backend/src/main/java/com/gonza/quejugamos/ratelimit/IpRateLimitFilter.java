package com.gonza.quejugamos.ratelimit;

import com.gonza.quejugamos.ratelimit.IpRateLimitProperties.Rule;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.server.PathContainer;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Limite de pedidos por IP (D-35). Corre antes que la seguridad, asi que tambien cuenta los pedidos sin login.
 * Pasado el limite responde 429 con {@code Retry-After} (la app de escritorio ya lo muestra como "esperá un
 * momento"). Si Redis falla, deja pasar: mejor sin limite un rato que la app caida para todos.
 */
public class IpRateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(IpRateLimitFilter.class);
    private static final long LOG_EVERY_MILLIS = 60_000;

    private record CompiledRule(String name, List<PathPattern> paths, int capacity, double refillPerSecond) {
    }

    private final TokenBucket bucket;
    private final boolean enabled;
    private final List<CompiledRule> rules = new ArrayList<>();
    private final CompiledRule defaultRule;
    private final List<PathPattern> exclude;
    /** Ultima vez que se aviso en el log por cada IP y regla, para no llenarlo. */
    private final Map<String, Long> lastLogged = new ConcurrentHashMap<>();

    public IpRateLimitFilter(TokenBucket bucket, IpRateLimitProperties properties) {
        this.bucket = bucket;
        this.enabled = properties.enabled();
        properties.rules().forEach((name, rule) -> rules.add(compile(name, rule)));
        this.defaultRule = new CompiledRule("default", List.of(),
                properties.defaultLimit().capacity(), properties.defaultLimit().perMinute() / 60.0);
        this.exclude = properties.exclude().stream().map(PathPatternParser.defaultInstance::parse).toList();
    }

    private static CompiledRule compile(String name, Rule rule) {
        return new CompiledRule(name, rule.paths().stream().map(PathPatternParser.defaultInstance::parse).toList(),
                rule.capacity(), rule.perMinute() / 60.0);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!enabled) {
            chain.doFilter(request, response);
            return;
        }
        PathContainer path = PathContainer.parsePath(request.getRequestURI().substring(request.getContextPath().length()));
        if (exclude.stream().anyMatch(p -> p.matches(path))) {
            chain.doFilter(request, response);
            return;
        }
        CompiledRule rule = rules.stream()
                .filter(r -> r.paths().stream().anyMatch(p -> p.matches(path)))
                .findFirst()
                .orElse(defaultRule);
        String ip = ClientIp.of(request);

        TokenBucket.Decision decision;
        try {
            decision = bucket.tryAcquire("ipratelimit:" + rule.name() + ":" + ip, rule.capacity(), rule.refillPerSecond());
        } catch (RuntimeException e) {
            warnOnce("redis", "No se pudo consultar el limite por IP (pasa sin limite): " + e.getMessage());
            chain.doFilter(request, response);
            return;
        }
        if (decision.allowed()) {
            chain.doFilter(request, response);
            return;
        }

        long seconds = Math.max(1, (decision.retryAfterMillis() + 999) / 1000);
        warnOnce(rule.name() + ":" + ip, "Limite por IP: " + ip + " paso el de '" + rule.name() + "' ("
                + request.getMethod() + " " + request.getRequestURI() + ")");
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(seconds));
        response.setContentType("application/problem+json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"Too Many Requests\",\"status\":429,"
                + "\"detail\":\"Demasiados pedidos. Probá de nuevo en " + seconds + (seconds == 1 ? " segundo" : " segundos")
                + ".\"}");
    }

    private void warnOnce(String key, String message) {
        long now = System.currentTimeMillis();
        Long previous = lastLogged.get(key);
        if (previous != null && now - previous < LOG_EVERY_MILLIS) {
            return;
        }
        if (lastLogged.size() > 10_000) {
            lastLogged.clear();
        }
        lastLogged.put(key, now);
        log.warn(message);
    }
}
