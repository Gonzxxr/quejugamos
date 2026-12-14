package com.gonza.quejugamos.common;

/** El pedido choca con el estado actual (por ejemplo, la sala esta llena o vencida). */
public class ConflictException extends DomainException {

    public ConflictException(String message) {
        super(message);
    }
}
