package com.gonza.quejugamos.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class RedirectUriPolicyTest {

    private final RedirectUriPolicy policy = new RedirectUriPolicy(AuthTestSupport.properties("https://steam.test/openid/login"));

    @ParameterizedTest
    @ValueSource(strings = {
        "quejugamos://auth",
        "http://127.0.0.1:53682/callback",
        "http://127.0.0.1:1/callback",
        "http://127.0.0.1:65535/callback"
    })
    void acceptsTheAppDeepLinkAndLoopbackCallbacks(String uri) {
        assertThat(policy.isAllowed(uri)).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "https://evil.com/callback",
        "http://evil.com/callback",
        "http://127.0.0.1.evil.com:80/callback",
        "http://127.0.0.1:80@evil.com/callback",
        "http://127.0.0.1:53682@evil.com/callback",
        "http://localhost:53682/callback",
        "http://127.0.0.1/callback",
        "http://127.0.0.1:53682/otra-ruta",
        "http://127.0.0.1:53682/callback/",
        "http://127.0.0.1:53682/callback?x=1",
        "http://127.0.0.1:0/callback",
        "http://127.0.0.1:65536/callback",
        "http://127.0.0.1:99999/callback",
        "https://127.0.0.1:53682/callback",
        "quejugamos://otra",
        "quejugamos://auth/extra",
        "QUEJUGAMOS://auth",
        "javascript:alert(1)",
        " quejugamos://auth",
        "//evil.com"
    })
    void rejectsEverythingElse(String uri) {
        assertThat(policy.isAllowed(uri)).isFalse();
    }

    @Test
    void rejectsAbsurdlyLongUris() {
        assertThat(policy.isAllowed("quejugamos://auth" + "a".repeat(300))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abcdefghijklmnop", "A_b-C_d-E_f-G_h-1234"})
    void acceptsWellFormedStates(String state) {
        assertThat(RedirectUriPolicy.isValidState(state)).isTrue();
    }

    @Test
    void theStateLengthLimitsAreInclusive() {
        assertThat(RedirectUriPolicy.isValidState("x".repeat(16))).isTrue();
        assertThat(RedirectUriPolicy.isValidState("x".repeat(128))).isTrue();
        assertThat(RedirectUriPolicy.isValidState("x".repeat(15))).isFalse();
        assertThat(RedirectUriPolicy.isValidState("x".repeat(129))).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"corto", "abcdefghijklmno", "con espacios en el medio", "con&amper=sand-12345", "estado\nsaltos-de-linea"})
    void rejectsMalformedStates(String state) {
        assertThat(RedirectUriPolicy.isValidState(state)).isFalse();
    }
}
