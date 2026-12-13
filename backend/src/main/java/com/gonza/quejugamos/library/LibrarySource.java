package com.gonza.quejugamos.library;

import com.gonza.quejugamos.identity.Provider;

/** Fuente de bibliotecas de usuario. Una implementacion por plataforma. */
public interface LibrarySource {

    Provider provider();

    /**
     * Pide la biblioteca de una cuenta.
     *
     * @throws com.gonza.quejugamos.ingestion.ExternalApiException si la plataforma falla
     */
    LibraryFetchResult fetch(String externalAccountId);
}
