package com.gonza.quejugamos.identity;

import java.util.List;
import java.util.Optional;

/** Lista de amigos de una cuenta en su plataforma. Una implementacion por plataforma. */
public interface FriendsSource {

    Provider provider();

    /**
     * @return los ids de los amigos en la plataforma; vacio si la lista es privada
     * @throws com.gonza.quejugamos.ingestion.ExternalApiException si la plataforma falla
     */
    Optional<List<String>> fetch(String externalAccountId);
}
