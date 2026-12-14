package com.gonza.quejugamos.auth;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class SecurityConfigTest {

    private static AuthProperties withSecret(String secret) {
        return new AuthProperties("http://localhost:8080", secret, Duration.ofMinutes(15), Duration.ofDays(30),
                Duration.ofSeconds(60), Duration.ofHours(6), "https://steamcommunity.com/openid/login", List.of());
    }

    @Test
    void refusesToStartWithoutASecret() {
        assertThatThrownBy(() -> new SecurityConfig().jwtSigningKey(withSecret("")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void refusesToStartWithANullSecret() {
        assertThatThrownBy(() -> new SecurityConfig().jwtSigningKey(withSecret(null)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void refusesAShortSecret() {
        assertThatThrownBy(() -> new SecurityConfig().jwtSigningKey(withSecret("corto")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theSecretNeverShowsUpInToString() {
        String text = withSecret("secreto-de-prueba-secreto-de-prueba-0123456789").toString();

        org.assertj.core.api.Assertions.assertThat(text).doesNotContain("secreto-de-prueba");
    }
}
