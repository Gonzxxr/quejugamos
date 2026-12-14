package com.gonza.quejugamos.auth;

import com.gonza.quejugamos.common.AuthException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Emite y renueva tokens. El de acceso es un JWT de vida corta; el de refresco es opaco, se guarda
 * hasheado y se rota en cada uso: si alguien presenta uno ya usado, se asume robo y se revocan todos
 * los del usuario.
 */
@Service
@Profile("web")
public class TokenService {

    static final String ISSUER = "quejugamos";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JwtEncoder encoder;
    private final JdbcClient jdbc;
    private final AuthProperties properties;
    private final Clock clock;

    public TokenService(JwtEncoder encoder, JdbcClient jdbc, AuthProperties properties, Clock clock) {
        this.encoder = encoder;
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public TokenResponse issue(long userId) {
        return TokenResponse.bearer(accessToken(userId), newRefreshToken(userId), properties.accessTtl().toSeconds());
    }

    /**
     * Cambia un token de refresco por un par nuevo. {@code noRollbackFor} es necesario: si se detecta
     * reuso, la revocacion de todos los tokens tiene que persistir aunque se lance la excepcion.
     */
    @Transactional(noRollbackFor = AuthException.class)
    public TokenResponse refresh(String refreshToken) {
        String hash = AuthCodeStore.sha256Hex(refreshToken);
        var row = jdbc.sql("""
                SELECT id, user_id, expires_at, revoked_at FROM refresh_token WHERE token_hash = :h FOR UPDATE
                """)
                .param("h", hash)
                .query((rs, i) -> new RefreshRow(
                        rs.getLong("id"),
                        rs.getLong("user_id"),
                        rs.getTimestamp("expires_at").toInstant(),
                        rs.getTimestamp("revoked_at") != null))
                .optional()
                .orElseThrow(() -> new AuthException("Token de refresco invalido"));

        if (row.revoked()) {
            revokeAll(row.userId());
            throw new AuthException("Token de refresco invalido");
        }
        if (!row.expiresAt().isAfter(clock.instant())) {
            throw new AuthException("Token de refresco vencido");
        }
        jdbc.sql("UPDATE refresh_token SET revoked_at = now() WHERE id = :id").param("id", row.id()).update();
        return issue(row.userId());
    }

    /** Cierra la sesion: revoca ese token de refresco. Si no existe, no hace nada. */
    @Transactional
    public void logout(String refreshToken) {
        jdbc.sql("UPDATE refresh_token SET revoked_at = now() WHERE token_hash = :h AND revoked_at IS NULL")
                .param("h", AuthCodeStore.sha256Hex(refreshToken))
                .update();
    }

    private void revokeAll(long userId) {
        jdbc.sql("UPDATE refresh_token SET revoked_at = now() WHERE user_id = :u AND revoked_at IS NULL")
                .param("u", userId)
                .update();
    }

    private String accessToken(long userId) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(userId))
                .issuedAt(now)
                .expiresAt(now.plus(properties.accessTtl()))
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private String newRefreshToken(long userId) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.sql("INSERT INTO refresh_token (user_id, token_hash, expires_at) VALUES (:u, :h, :e)")
                .param("u", userId)
                .param("h", AuthCodeStore.sha256Hex(token))
                .param("e", java.sql.Timestamp.from(clock.instant().plus(properties.refreshTtl())))
                .update();
        return token;
    }

    private record RefreshRow(long id, long userId, Instant expiresAt, boolean revoked) {
    }
}
