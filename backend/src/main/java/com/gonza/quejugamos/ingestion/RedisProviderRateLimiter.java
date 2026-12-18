package com.gonza.quejugamos.ingestion;

import com.gonza.quejugamos.ratelimit.RedisTokenBucket;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Cupo de pedidos a cada proveedor externo, con el token bucket de Redis compartido ({@link RedisTokenBucket}). */
@Component
public class RedisProviderRateLimiter implements ProviderRateLimiter {

    private final RedisTokenBucket bucket;
    private final RateLimitProperties properties;

    public RedisProviderRateLimiter(StringRedisTemplate redis, RateLimitProperties properties) {
        this.bucket = new RedisTokenBucket(redis);
        this.properties = properties;
    }

    @Override
    public boolean tryAcquire(String provider) {
        RateLimitProperties.Limit limit = properties.forProvider(provider);
        return bucket.tryAcquire("ratelimit:" + provider.toLowerCase(), limit.capacity(), limit.refillPerSecond()).allowed();
    }
}
