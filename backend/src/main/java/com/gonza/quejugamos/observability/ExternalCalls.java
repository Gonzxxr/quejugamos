package com.gonza.quejugamos.observability;

import com.gonza.quejugamos.ingestion.ExternalApiException;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Timer;
import java.util.function.Supplier;

/**
 * Cuanto tardan y como terminan los pedidos a las APIs externas (D-45). Se mide aca y no en el cliente HTTP porque
 * SteamSpy contesta 200 con un texto de error: para HTTP salio bien, para nosotros no.
 *
 * <p>Usa el registro global de Micrometer (Spring Boot le conecta el suyo), asi las fuentes no lo reciben por
 * constructor. Las etiquetas son siempre textos fijos: nunca un Steam ID ni una URL, que puede llevar la clave.
 */
public final class ExternalCalls {

    public static final String NAME = "quejugamos.external.calls";

    private ExternalCalls() {
    }

    public static <T> T timed(String provider, String operation, Supplier<T> call) {
        Timer.Sample sample = Timer.start();
        String outcome = "error";
        try {
            T result = call.get();
            outcome = "ok";
            return result;
        } catch (ExternalApiException e) {
            outcome = e.isRetryable() ? "retryable" : "error";
            throw e;
        } finally {
            sample.stop(Metrics.timer(NAME, "provider", provider, "operation", operation, "outcome", outcome));
        }
    }
}
