package com.gonza.quejugamos.identity;

import java.util.Optional;

/** Perfil publico (nombre y avatar) de una cuenta. Una implementacion por plataforma. */
public interface ProfileSource {

    Provider provider();

    /**
     * @return vacio si la plataforma no conoce esa cuenta o no tiene un nombre usable
     * @throws com.gonza.quejugamos.ingestion.ExternalApiException si la plataforma falla
     */
    Optional<PlayerProfile> fetch(String externalAccountId);
}
