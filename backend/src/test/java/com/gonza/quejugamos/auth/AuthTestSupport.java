package com.gonza.quejugamos.auth;

import java.time.Duration;
import java.util.List;

final class AuthTestSupport {

    static final String STEAM_ID = "76561198000000438";
    static final String STATE = "estado-aleatorio-1234567890";
    static final String REDIRECT = "http://127.0.0.1:53682/callback";
    static final String BASE_URL = "http://localhost:8080";

    private AuthTestSupport() {
    }

    static AuthProperties properties(String steamOpenidUrl) {
        return new AuthProperties(
                BASE_URL,
                "secreto-de-prueba-secreto-de-prueba-0123456789",
                Duration.ofMinutes(15),
                Duration.ofDays(30),
                Duration.ofSeconds(60),
                Duration.ofHours(6),
                steamOpenidUrl,
                List.of("quejugamos://auth"));
    }
}
