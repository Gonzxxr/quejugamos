package com.gonza.quejugamos.common;

/** El usuario hizo demasiados intentos seguidos. */
public class TooManyRequestsException extends DomainException {

    public TooManyRequestsException(String message) {
        super(message);
    }
}
