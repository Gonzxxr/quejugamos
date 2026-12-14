package com.gonza.quejugamos.auth;

import com.gonza.quejugamos.common.AuthException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Codigos de un solo uso que la app canjea por tokens despues del login con Steam. Viven poco tiempo
 * en Redis, solo se guarda su hash y estan atados al {@code state} que genero la app, de modo que
 * un codigo robado no sirve sin ese state.
 */
@Component
@Profile("web")
public class AuthCodeStore {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redis;
    private final AuthProperties properties;

    public AuthCodeStore(StringRedisTemplate redis, AuthProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    public String issue(long userId, String state) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        redis.opsForValue().set(key(code), userId + ":" + state, properties.codeTtl());
        return code;
    }

    /**
     * Canjea el codigo y lo consume. Si el state no coincide, el codigo tambien se consume.
     *
     * @return el id del usuario
     */
    public long redeem(String code, String state) {
        String stored = redis.opsForValue().getAndDelete(key(code));
        if (stored == null) {
            throw new AuthException("Codigo invalido o vencido");
        }
        int separator = stored.indexOf(':');
        String storedState = stored.substring(separator + 1);
        boolean sameState = MessageDigest.isEqual(
                storedState.getBytes(StandardCharsets.UTF_8), state.getBytes(StandardCharsets.UTF_8));
        if (!sameState) {
            throw new AuthException("Codigo invalido o vencido");
        }
        return Long.parseLong(stored.substring(0, separator));
    }

    private static String key(String code) {
        return "authcode:" + sha256Hex(code);
    }

    static String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
