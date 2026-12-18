package com.gonza.quejugamos.ratelimit;

import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * Token bucket en Redis. El calculo se hace dentro de un script Lua para que sea atomico aunque haya varios
 * procesos pidiendo a la vez, y usa el reloj de Redis para no depender de la hora de cada maquina. Devuelve
 * cuantos milisegundos faltan para la proxima ficha (0 = habia ficha y se uso).
 */
@Component
public class RedisTokenBucket implements TokenBucket {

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
            local wait = 0
            if tokens >= 1 then
                tokens = tokens - 1
            else
                wait = math.max(1, math.ceil((1 - tokens) * 1000 / refill))
            end
            redis.call('HSET', KEYS[1], 'tokens', tostring(tokens), 'ts', tostring(now))
            redis.call('PEXPIRE', KEYS[1], math.ceil(capacity / refill * 1000) + 1000)
            return wait
            """;

    private static final DefaultRedisScript<Long> TOKEN_BUCKET = new DefaultRedisScript<>(SCRIPT, Long.class);

    private final StringRedisTemplate redis;

    public RedisTokenBucket(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Decision tryAcquire(String key, int capacity, double refillPerSecond) {
        Long wait = redis.execute(TOKEN_BUCKET, List.of(key), String.valueOf(capacity), String.valueOf(refillPerSecond));
        if (wait == null) {
            throw new IllegalStateException("Redis no devolvio nada para " + key);
        }
        return wait == 0 ? Decision.ALLOWED : new Decision(false, wait);
    }
}
