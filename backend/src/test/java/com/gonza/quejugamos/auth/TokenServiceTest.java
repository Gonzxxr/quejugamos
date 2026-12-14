package com.gonza.quejugamos.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gonza.quejugamos.common.AuthException;
import com.gonza.quejugamos.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class TokenServiceTest extends IntegrationTestBase {

    @Autowired
    TokenService tokens;

    @Autowired
    JwtDecoder decoder;

    long userId;

    @BeforeEach
    void setUpUser() {
        userId = createUser("gonza");
    }

    @Test
    void issuesASignedAccessTokenForTheUser() {
        TokenResponse response = tokens.issue(userId);

        Jwt jwt = decoder.decode(response.accessToken());
        assertThat(jwt.getSubject()).isEqualTo(String.valueOf(userId));
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("quejugamos");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresInSeconds()).isEqualTo(900);
        assertThat(jwt.getExpiresAt()).isAfter(jwt.getIssuedAt());
    }

    @Test
    void onlyTheHashOfTheRefreshTokenIsStored() {
        TokenResponse response = tokens.issue(userId);

        String stored = jdbc.queryForObject("SELECT token_hash FROM refresh_token", String.class);

        assertThat(stored).hasSize(64).isNotEqualTo(response.refreshToken());
        assertThat(response.refreshToken()).hasSizeGreaterThanOrEqualTo(40);
    }

    @Test
    void refreshingRotatesTheToken() {
        TokenResponse first = tokens.issue(userId);

        TokenResponse second = tokens.refresh(first.refreshToken());

        assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
        assertThat(decoder.decode(second.accessToken()).getSubject()).isEqualTo(String.valueOf(userId));
        assertThat(activeTokens()).isEqualTo(1);
    }

    @Test
    void reusingAnAlreadyUsedRefreshTokenRevokesEveryTokenOfTheUser() {
        TokenResponse first = tokens.issue(userId);
        TokenResponse second = tokens.refresh(first.refreshToken());

        // Alguien presenta el primero otra vez: es una senal de robo.
        assertThatThrownBy(() -> tokens.refresh(first.refreshToken())).isInstanceOf(AuthException.class);

        // La revocacion tiene que haber persistido aunque se lanzo la excepcion, y alcanza al token nuevo.
        assertThat(activeTokens()).isZero();
        assertThatThrownBy(() -> tokens.refresh(second.refreshToken())).isInstanceOf(AuthException.class);
    }

    @Test
    void reuseDetectionDoesNotTouchOtherUsers() {
        long other = createUser("amigo");
        TokenResponse mine = tokens.issue(userId);
        TokenResponse theirs = tokens.issue(other);
        tokens.refresh(mine.refreshToken());

        assertThatThrownBy(() -> tokens.refresh(mine.refreshToken())).isInstanceOf(AuthException.class);

        assertThat(tokens.refresh(theirs.refreshToken()).refreshToken()).isNotBlank();
    }

    @Test
    void anExpiredRefreshTokenIsRejected() {
        TokenResponse response = tokens.issue(userId);
        jdbc.update("UPDATE refresh_token SET expires_at = now() - interval '1 second'");

        assertThatThrownBy(() -> tokens.refresh(response.refreshToken())).isInstanceOf(AuthException.class);
    }

    @Test
    void anUnknownRefreshTokenIsRejected() {
        assertThatThrownBy(() -> tokens.refresh("no-existe")).isInstanceOf(AuthException.class);
    }

    @Test
    void logoutRevokesTheToken() {
        TokenResponse response = tokens.issue(userId);

        tokens.logout(response.refreshToken());

        assertThat(activeTokens()).isZero();
        assertThatThrownBy(() -> tokens.refresh(response.refreshToken())).isInstanceOf(AuthException.class);
    }

    @Test
    void logoutWithAnUnknownTokenDoesNothing() {
        tokens.issue(userId);

        tokens.logout("no-existe");

        assertThat(activeTokens()).isEqualTo(1);
    }

    @Test
    void deletingTheUserDeletesTheirTokens() {
        tokens.issue(userId);

        jdbc.update("DELETE FROM app_user WHERE id = ?", userId);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM refresh_token", Integer.class)).isZero();
    }

    private int activeTokens() {
        return jdbc.queryForObject("SELECT count(*) FROM refresh_token WHERE revoked_at IS NULL", Integer.class);
    }
}
