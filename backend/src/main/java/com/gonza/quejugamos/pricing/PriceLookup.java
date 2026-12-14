package com.gonza.quejugamos.pricing;

/**
 * Resultado de pedir el precio de un juego.
 *
 * @param price null si es gratis o no se vende
 */
public record PriceLookup(Status status, PriceInfo price) {

    public enum Status {
        /** Tiene precio. */
        PRICED,
        /** La tienda no informa precio: es gratis o no se puede comprar. */
        NO_PRICE,
        /** La tienda no tiene el juego. */
        UNAVAILABLE
    }

    public static PriceLookup priced(PriceInfo price) {
        return new PriceLookup(Status.PRICED, price);
    }

    public static PriceLookup noPrice() {
        return new PriceLookup(Status.NO_PRICE, null);
    }

    public static PriceLookup unavailable() {
        return new PriceLookup(Status.UNAVAILABLE, null);
    }
}
