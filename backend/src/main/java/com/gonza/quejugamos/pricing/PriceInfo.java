package com.gonza.quejugamos.pricing;

/** Precio de un juego en la tienda, en centavos de dolar (Steam cobra en USD en Argentina). */
public record PriceInfo(int finalUsdCents, int initialUsdCents, int discountPercent) {

    public PriceInfo {
        if (finalUsdCents < 0 || initialUsdCents < 0 || discountPercent < 0 || discountPercent > 100) {
            throw new IllegalArgumentException("Precio invalido");
        }
    }
}
