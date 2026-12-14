package com.gonza.quejugamos.pricing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Optional;

/**
 * Convierte USD a pesos con una cotizacion y unos impuestos fijos. Se arma una vez por pedido
 * ({@link PriceService#converter()}) para no consultar la base por cada juego.
 *
 * <p>{@code pesos = USD x cotizacion oficial x (1 + suma de impuestos)}. Los impuestos se suman sobre la misma
 * base (cada percepcion se calcula sobre el precio en pesos), no se componen.
 */
public record ArsConverter(BigDecimal usdArsRate, BigDecimal totalTaxRate, Instant rateObservedAt) {

    /** Sin cotizacion todavia no se puede convertir. */
    public static final ArsConverter UNAVAILABLE = new ArsConverter(null, BigDecimal.ZERO, null);

    public boolean available() {
        return usdArsRate != null;
    }

    public Optional<ArsPrice> toArs(int usdCents) {
        if (!available()) {
            return Optional.empty();
        }
        long pesos = BigDecimal.valueOf(usdCents)
                .movePointLeft(2)
                .multiply(usdArsRate)
                .multiply(BigDecimal.ONE.add(totalTaxRate))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
        return Optional.of(new ArsPrice(pesos, usdArsRate, totalTaxRate, rateObservedAt));
    }
}
