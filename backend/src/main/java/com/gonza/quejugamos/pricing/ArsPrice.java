package com.gonza.quejugamos.pricing;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Precio final estimado en pesos.
 *
 * @param pesos        redondeado a pesos enteros
 * @param usdArsRate   cotizacion oficial usada
 * @param totalTaxRate suma de los impuestos aplicados (0,53 = 53%)
 * @param rateObservedAt de cuando es la cotizacion
 */
public record ArsPrice(long pesos, BigDecimal usdArsRate, BigDecimal totalTaxRate, Instant rateObservedAt) {
}
