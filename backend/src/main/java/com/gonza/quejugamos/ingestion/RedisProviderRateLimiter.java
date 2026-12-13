package com.gonza.quejugamos.ingestion;

import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * Token bucket en Redis. El calculo se hace dentro de un script Lua para que sea atomico aunque
 * varios workers pidan cupo a la vez, y usa el reloj de Redis para no depender de la hora de cada maquina.
 */
@Component
public class RedisProviderRateLimiter implements ProviderRateLimiter {

    private static final String SCRIPT = """
            local capacity = tonumber(ARGV[1])
            local refill = tonumber(ARGV[2])
            local t = redis.call('TIME')
            local now = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
            local data = redis.call('HMGET', KEYS[1], 'tokens', 'ts')
            local tokens = tonumber(data[1])
            local ts = tonumber(data[2])
            if tokens == nil then
                tokens = capacity
                ts = now
            end
            local elapsed = math.max(0, now - ts)
            tokens = math.min(capacity, tokens + elapsed * refill / 1000)
            local allowed = 0
            if tokens >= 1 then
                tokens = tokens - 1
                allowed = 1
            end
            redis.call('HSET', KEYS[1], 'tokens', tostring(tokens), 'ts', tostring(now))
            redis.call('PEXPIRE', KEYS[1], math.ceil(capacity / refill * 1000) + 1000)
            return allowed
            """;

    private static final DefaultRedisScript<Long> TOKEN_BUCKET = new DefaultRedisScript<>(SCRIPT, Long.class);

    private final StringRedisTemplate redis;
    private final RateLimitProperties properties;

    public RedisProviderRateLimiter(StringRedisTemplate redis, RateLimitProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    @Override
    public boolean tryAcquire(String provider) {
        RateLimitProperties.Limit limit = properties.forProvider(provider);
        Long allowed = redis.execute(
                TOKEN_BUCKET,
                List.of("ratelimit:" + provider.toLowerCase()),
                String.valueOf(limit.capacity()),
                String.valueOf(limit.refillPerSecond()));
        return allowed != null && allowed == 1L;
    }
}
