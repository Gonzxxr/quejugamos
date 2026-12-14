package com.gonza.quejugamos.catalog;

import com.gonza.quejugamos.identity.Provider;
import java.util.Optional;

/** Fuente de fichas de catalogo. Una implementacion por plataforma. */
public interface CatalogSource {

    Provider provider();

    /**
     * @return la ficha, o vacio si la plataforma no tiene ese juego (retirado, bloqueado por region, etc.)
     * @throws com.gonza.quejugamos.ingestion.ExternalApiException si la plataforma falla
     */
    Optional<CatalogEntry> fetch(String externalId);
}
