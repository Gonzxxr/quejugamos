package com.gonza.quejugamos.ingestion;

import com.gonza.quejugamos.common.DomainException;

/**
 * Fallo al hablar con una API externa. {@code retryable} indica si tiene sentido reintentar
 * (caida, 429, 5xx) o no (key invalida, pedido mal formado).
 */
public class ExternalApiException extends DomainException {

    private final boolean retryable;

    public ExternalApiException(String message, boolean retryable) {
        super(message);
        this.retryable = retryable;
    }

    public ExternalApiException(String message, boolean retryable, Throwable cause) {
        super(message, cause);
        this.retryable = retryable;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
