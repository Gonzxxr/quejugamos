package com.gonza.quejugamos.observability;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Le da las metricas a Prometheus en {@code http://127.0.0.1:<puerto>/metrics} (D-45).
 *
 * <p>No va por el puerto de la API porque el Funnel publica todo lo que atiende ese puerto. Tampoco por el puerto
 * aparte de Actuator: se llevaria {@code /actuator/health}, que usan la app, el despliegue y la senal de vida, y el
 * worker no tiene servidor web. Escucha solo en la propia maquina, sin opcion de abrirlo.
 */
@Component
public class MetricsServer implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(MetricsServer.class);
    private static final String CONTENT_TYPE = "text/plain; version=0.0.4; charset=utf-8";

    private final Integer port;
    private final PrometheusMeterRegistry registry;
    private volatile HttpServer server;

    public MetricsServer(MetricsProperties properties, ObjectProvider<PrometheusMeterRegistry> registry) {
        this.port = properties.port();
        this.registry = registry.getIfAvailable();
    }

    @Override
    public void start() {
        if (port == null || registry == null) {
            return;
        }
        try {
            HttpServer created = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
            created.createContext("/metrics", this::handle);
            created.start();
            server = created;
            log.info("Metricas en http://127.0.0.1:{}/metrics", created.getAddress().getPort());
        } catch (IOException e) {
            // Sin metricas la app funciona igual: no vale la pena no arrancar por esto.
            log.error("No se pudieron publicar las metricas en el puerto {}", port, e);
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!"GET".equals(exchange.getRequestMethod()) || !"/metrics".equals(exchange.getRequestURI().getPath())) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            byte[] body = registry.scrape().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", CONTENT_TYPE);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    /** Donde quedo escuchando, o null si esta apagado. */
    InetSocketAddress address() {
        HttpServer current = server;
        return current == null ? null : current.getAddress();
    }

    @Override
    public void stop() {
        HttpServer current = server;
        if (current != null) {
            current.stop(0);
            server = null;
        }
    }

    @Override
    public boolean isRunning() {
        return server != null;
    }
}
