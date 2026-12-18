package com.gonza.quejugamos.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/** De qué IP viene un pedido (D-35): detrás de Tailscale Funnel todo llega desde 127.0.0.1. */
class ClientIpTest {

    private static String ip(String remoteAddr, String forwardedFor) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr(remoteAddr);
        if (forwardedFor != null) {
            req.addHeader("X-Forwarded-For", forwardedFor);
        }
        return ClientIp.of(req);
    }

    @Test
    void throughFunnelItIsTheForwardedAddress() {
        assertThat(ip("127.0.0.1", "203.0.113.7")).isEqualTo("203.0.113.7");
        assertThat(ip("0:0:0:0:0:0:0:1", "203.0.113.7")).isEqualTo("203.0.113.7");
        assertThat(ip("::1", "203.0.113.7")).isEqualTo("203.0.113.7");
    }

    @Test
    void aFakeHeaderSentByTheClientDoesNotWin() {
        // El cliente manda "1.2.3.4" y Funnel agrega la IP real al final: vale la última.
        assertThat(ip("127.0.0.1", "1.2.3.4, 203.0.113.7")).isEqualTo("203.0.113.7");
        assertThat(ip("127.0.0.1", "1.2.3.4,203.0.113.7 ")).isEqualTo("203.0.113.7");
    }

    @Test
    void fromOutsideTheHeaderIsIgnored() {
        // Si alguien llegara directo (sin el proxy local), la cabecera la escribió él: no se le cree.
        assertThat(ip("200.1.2.3", "1.2.3.4")).isEqualTo("200.1.2.3");
    }

    @Test
    void withoutHeaderItIsTheConnection() {
        assertThat(ip("127.0.0.1", null)).isEqualTo("127.0.0.1");
        assertThat(ip("127.0.0.1", "  ")).isEqualTo("127.0.0.1");
        assertThat(ip("127.0.0.1", " , ")).isEqualTo("127.0.0.1");
    }
}
