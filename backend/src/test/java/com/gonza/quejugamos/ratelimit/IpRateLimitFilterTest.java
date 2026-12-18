package com.gonza.quejugamos.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.ratelimit.IpRateLimitProperties.Limit;
import com.gonza.quejugamos.ratelimit.IpRateLimitProperties.Rule;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** El filtro con un balde de mentira: qué regla toca, qué responde y qué pasa si Redis falla (D-35). */
class IpRateLimitFilterTest {

    /** Anota qué claves se pidieron y deja pasar hasta {@code allowed} pedidos por clave. */
    static class FakeBucket implements TokenBucket {
        final List<String> keys = new ArrayList<>();
        final Map<String, Integer> counts = new LinkedHashMap<>();
        int allowed = Integer.MAX_VALUE;
        boolean broken;

        @Override
        public Decision tryAcquire(String key, int capacity, double refillPerSecond) {
            if (broken) {
                throw new IllegalStateException("Redis caído");
            }
            keys.add(key + "|" + capacity + "|" + refillPerSecond);
            int n = counts.merge(key, 1, Integer::sum);
            return n <= allowed ? Decision.ALLOWED : new Decision(false, 4_200);
        }
    }

    static IpRateLimitProperties props() {
        Map<String, Rule> rules = new LinkedHashMap<>();
        rules.put("codigos", new Rule(List.of("/unirme/**", "/api/v1/rooms/join"), 10, 10));
        rules.put("recomendaciones", new Rule(List.of("/api/v1/me/recommendations", "/api/v1/rooms/*/recommendations"), 40, 30));
        return new IpRateLimitProperties(true, new Limit(300, 300), rules, List.of("/actuator/health", "/actuator/health/**"));
    }

    final FakeBucket bucket = new FakeBucket();
    IpRateLimitFilter filter = new IpRateLimitFilter(bucket, props());

    MockHttpServletResponse send(String method, String path, String ip) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest(method, path);
        req.setRemoteAddr("127.0.0.1");
        req.addHeader("X-Forwarded-For", ip);
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(req, res, chain);
        if (res.getStatus() == 200) {
            assertThat(chain.getRequest()).as("si pasa, sigue la cadena").isNotNull();
        } else {
            assertThat(chain.getRequest()).as("si se corta, no sigue").isNull();
        }
        return res;
    }

    @Test
    void eachPathUsesItsRuleAndTheRestTheDefault() throws Exception {
        send("GET", "/unirme/ABC234", "1.1.1.1");
        send("POST", "/api/v1/rooms/join", "1.1.1.1");
        send("POST", "/api/v1/rooms/7/recommendations", "1.1.1.1");
        send("GET", "/api/v1/rooms/7/recommendations/latest", "1.1.1.1");
        send("GET", "/api/v1/me", "1.1.1.1");

        assertThat(bucket.keys).containsExactly(
                "ipratelimit:codigos:1.1.1.1|10|" + (10 / 60.0),
                "ipratelimit:codigos:1.1.1.1|10|" + (10 / 60.0),
                "ipratelimit:recomendaciones:1.1.1.1|40|0.5",
                "ipratelimit:default:1.1.1.1|300|5.0",
                "ipratelimit:default:1.1.1.1|300|5.0");
    }

    @Test
    void overTheLimitItAnswers429WithRetryAfter() throws Exception {
        bucket.allowed = 0;

        MockHttpServletResponse res = send("GET", "/unirme/ABC234", "1.1.1.1");

        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(res.getHeader("Retry-After")).isEqualTo("5"); // 4,2 s redondeado para arriba
        assertThat(res.getContentType()).startsWith("application/problem+json");
        assertThat(res.getContentAsString()).contains("\"status\":429").contains("Probá de nuevo en 5 segundos.");
    }

    @Test
    void oneSecondIsSingular() throws Exception {
        filter = new IpRateLimitFilter(new TokenBucket() {
            @Override
            public Decision tryAcquire(String key, int capacity, double refillPerSecond) {
                return new Decision(false, 300);
            }
        }, props());

        assertThat(send("GET", "/unirme/ABC234", "1.1.1.1").getContentAsString()).contains("Probá de nuevo en 1 segundo.");
    }

    @Test
    void healthIsNeverLimitedNorCounted() throws Exception {
        bucket.allowed = 0;

        assertThat(send("GET", "/actuator/health", "1.1.1.1").getStatus()).isEqualTo(200);
        assertThat(send("GET", "/actuator/health/liveness", "1.1.1.1").getStatus()).isEqualTo(200);
        assertThat(bucket.keys).isEmpty();
    }

    @Test
    void ifRedisFailsEverythingPasses() throws Exception {
        bucket.broken = true;

        assertThat(send("GET", "/unirme/ABC234", "1.1.1.1").getStatus()).isEqualTo(200);
    }

    @Test
    void turnedOffItDoesNothing() throws Exception {
        IpRateLimitProperties p = props();
        IpRateLimitFilter off = new IpRateLimitFilter(bucket,
                new IpRateLimitProperties(false, p.defaultLimit(), p.rules(), p.exclude()));
        bucket.allowed = 0;

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/unirme/ABC234");
        MockHttpServletResponse res = new MockHttpServletResponse();
        off.doFilter(req, res, new MockFilterChain());

        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(bucket.keys).isEmpty();
    }
}
