package com.gonza.quejugamos.auth;

import static com.gonza.quejugamos.auth.AuthTestSupport.STATE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gonza.quejugamos.common.AuthException;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AuthCodeStoreTest extends IntegrationTestBase {

    @Autowired
    AuthCodeStore store;

    @Test
    void aCodeIsRedeemedForTheUserItWasIssuedTo() {
        String code = store.issue(42, STATE);

        assertThat(store.redeem(code, STATE)).isEqualTo(42);
    }

    @Test
    void aCodeWorksOnlyOnce() {
        String code = store.issue(42, STATE);
        store.redeem(code, STATE);

        assertThatThrownBy(() -> store.redeem(code, STATE)).isInstanceOf(AuthException.class);
    }

    @Test
    void aCodeWithTheWrongStateIsRejectedAndBurned() {
        String code = store.issue(42, STATE);

        assertThatThrownBy(() -> store.redeem(code, "otro-estado-1234567890")).isInstanceOf(AuthException.class);
        // Quien lo robo no puede reintentar, y el dueno legitimo tendra que volver a loguearse.
        assertThatThrownBy(() -> store.redeem(code, STATE)).isInstanceOf(AuthException.class);
    }

    @Test
    void anUnknownCodeIsRejected() {
        assertThatThrownBy(() -> store.redeem("no-existe", STATE)).isInstanceOf(AuthException.class);
    }

    @Test
    void twoCodesAreIndependentAndUnpredictable() {
        String a = store.issue(1, STATE);
        String b = store.issue(2, STATE);

        assertThat(a).isNotEqualTo(b).hasSizeGreaterThanOrEqualTo(40);
        assertThat(store.redeem(b, STATE)).isEqualTo(2);
        assertThat(store.redeem(a, STATE)).isEqualTo(1);
    }

    @Test
    void aCodeExpires() throws Exception {
        String code = store.issue(42, STATE);
        Set<String> keys = redis.keys("authcode:*");
        assertThat(keys).hasSize(1);
        // El TTL real es de 60 s; se acorta para no esperar un minuto en el test.
        redis.expire(keys.iterator().next(), java.time.Duration.ofMillis(300));

        Thread.sleep(500);

        assertThatThrownBy(() -> store.redeem(code, STATE)).isInstanceOf(AuthException.class);
    }

    @Test
    void theStoredKeyHasATtlAndDoesNotContainTheCode() {
        String code = store.issue(42, STATE);

        Set<String> keys = redis.keys("authcode:*");
        String key = keys.iterator().next();

        assertThat(key).doesNotContain(code);
        assertThat(redis.getExpire(key)).isBetween(1L, 60L);
    }
}
