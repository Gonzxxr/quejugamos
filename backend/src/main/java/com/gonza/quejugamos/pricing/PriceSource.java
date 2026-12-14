package com.gonza.quejugamos.pricing;

import java.util.List;
import java.util.Map;

/** Precios en lote. Una implementacion por plataforma. */
public interface PriceSource {

    /** Hasta cuantos juegos acepta en un pedido. */
    int maxBatch();

    /** @return id externo del juego a su precio; los que no vinieron en la respuesta no estan en el mapa */
    Map<String, PriceLookup> prices(List<String> externalIds);
}
