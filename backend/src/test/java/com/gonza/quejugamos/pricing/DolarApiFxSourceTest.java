package com.gonza.quejugamos.pricing;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.gonza.quejugamos.ingestion.ExternalApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@WireMockTest
class DolarApiFxSourceTest {

    private DolarApiFxSource source;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wm) {
        source = new DolarApiFxSource(new PricingProperties("AR", wm.getHttpBaseUrl(), 100));
    }

    private static void respond(int status, String body) {
        WireMock.stubFor(get(urlPathEqualTo("/v1/dolares/oficial"))
                .willReturn(aResponse().withStatus(status).withHeader("Content-Type", "application/json").withBody(body)));
    }

    @Test
    void readsTheOfficialSellRateFromARealShapedResponse() {
        respond(200, """
                {"moneda":"USD","casa":"oficial","nombre":"Oficial","compra":1605,"venta":1655,
                 "fechaActualizacion":"2026-12-11T18:55:00.000Z"}
                """);

        assertThat(source.officialSell()).isEqualByComparingTo("1655");
    }

    @Test
    void rejectsAResponseWithoutAValidRate() {
        respond(200, "{\"venta\":null}");
        assertThatThrownBy(() -> source.officialSell()).isInstanceOf(ExternalApiException.class);
        respond(200, "{\"venta\":0}");
        assertThatThrownBy(() -> source.officialSell()).isInstanceOf(ExternalApiException.class);
    }

    @Test
    void serverErrorsAreRetryable() {
        respond(502, "");

        assertThatThrownBy(() -> source.officialSell())
                .isInstanceOfSatisfying(ExternalApiException.class, e -> assertThat(e.isRetryable()).isTrue());
    }
}
