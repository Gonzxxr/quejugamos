package com.gonza.quejugamos.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gonza.quejugamos.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** El límite por IP de punta a punta, con Redis real y los valores de application.yml (D-35). */
@AutoConfigureMockMvc
class IpRateLimitTest extends IntegrationTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    RedisTokenBucket bucket;

    @Autowired
    IpRateLimitProperties properties;

    private int codeBurst() {
        return properties.rules().get("codigos").capacity();
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder req, String ip) throws Exception {
        return mvc.perform(req.with(r -> {
            r.setRemoteAddr("127.0.0.1");
            return r;
        }).header("X-Forwarded-For", ip)).andReturn().getResponse();
    }

    @Test
    void pastTheBurstRoomCodesAreRefused() throws Exception {
        for (int i = 0; i < codeBurst(); i++) {
            assertThat(send(get("/unirme/ABC23" + (i % 8 + 2)), "190.1.1.1").getStatus()).isEqualTo(200);
        }

        MockHttpServletResponse oneMore = send(get("/unirme/ABC234"), "190.1.1.1");

        assertThat(oneMore.getStatus()).isEqualTo(429);
        assertThat(Integer.parseInt(oneMore.getHeader("Retry-After"))).isBetween(1, 7);
        // Otra IP no se entera.
        assertThat(send(get("/unirme/ABC234"), "190.2.2.2").getStatus()).isEqualTo(200);
    }

    @Test
    void joiningARoomSharesTheCodeLimitEvenWithoutLogin() throws Exception {
        for (int i = 0; i < codeBurst(); i++) {
            send(post("/api/v1/rooms/join"), "190.3.3.3");
        }

        assertThat(send(post("/api/v1/rooms/join"), "190.3.3.3").getStatus()).isEqualTo(429);
        assertThat(send(get("/unirme/ABC234"), "190.3.3.3").getStatus()).isEqualTo(429);
    }

    @Test
    void healthStillAnswersWhenTheIpIsBlocked() throws Exception {
        for (int i = 0; i <= codeBurst(); i++) {
            send(get("/unirme/ABC234"), "190.4.4.4");
        }

        assertThat(send(get("/actuator/health"), "190.4.4.4").getStatus()).isEqualTo(200);
    }

    @Test
    void theBucketRefillsAndTellsHowLongToWait() throws Exception {
        assertThat(bucket.tryAcquire("prueba", 1, 20).allowed()).isTrue();

        TokenBucket.Decision denied = bucket.tryAcquire("prueba", 1, 20);
        assertThat(denied.allowed()).isFalse();
        assertThat(denied.retryAfterMillis()).isBetween(1L, 50L);

        Thread.sleep(80);
        assertThat(bucket.tryAcquire("prueba", 1, 20).allowed()).isTrue();
    }
}
