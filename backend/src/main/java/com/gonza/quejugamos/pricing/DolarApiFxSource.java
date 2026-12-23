package com.gonza.quejugamos.pricing;

import com.fasterxml.jackson.databind.JsonNode;
import com.gonza.quejugamos.ingestion.ExternalApiException;
import com.gonza.quejugamos.observability.ExternalCalls;
import java.math.BigDecimal;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Cotizacion del dolar oficial (venta) desde dolarapi.com. Se usa el oficial y no el "tarjeta" porque el
 * tarjeta ya incluye la percepcion de Ganancias, que aca esta como una regla de impuestos aparte.
 */
@Component
public class DolarApiFxSource {

    static final String SOURCE = "dolarapi-oficial";

    private final RestClient client;

    public DolarApiFxSource(PricingProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(15000);
        this.client = RestClient.builder()
                .baseUrl(properties.dolarApiUrl())
                .requestFactory(factory)
                .defaultHeader("User-Agent", "quejugamos/0.1")
                .build();
    }

    public BigDecimal officialSell() {
        return ExternalCalls.timed("dolarapi", "rate", () -> fetchOfficialSell());
    }

    private BigDecimal fetchOfficialSell() {
        JsonNode body;
        try {
            body = client.get().uri("/v1/dolares/oficial").retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            throw new ExternalApiException("dolarapi respondio HTTP " + status, status == 429 || status >= 500);
        } catch (ResourceAccessException e) {
            throw new ExternalApiException("No se pudo conectar con dolarapi", true);
        }
        JsonNode venta = body == null ? null : body.get("venta");
        if (venta == null || !venta.isNumber() || venta.decimalValue().signum() <= 0) {
            throw new ExternalApiException("dolarapi no trajo una cotizacion de venta valida", true);
        }
        return venta.decimalValue();
    }
}
