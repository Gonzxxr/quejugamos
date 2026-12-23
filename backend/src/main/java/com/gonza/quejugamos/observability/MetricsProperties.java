package com.gonza.quejugamos.observability;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param port          donde Prometheus lee las metricas, solo desde la misma maquina. Vacio = apagado; 0 = uno libre
 * @param queueInterval cada cuanto se mide la cola
 */
@ConfigurationProperties("quejugamos.metrics")
public record MetricsProperties(Integer port, Duration queueInterval) {
}
