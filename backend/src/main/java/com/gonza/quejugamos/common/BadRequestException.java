package com.gonza.quejugamos.common;

/** El pedido del cliente es invalido (parametros faltantes o mal formados). */
public class BadRequestException extends DomainException {

    public BadRequestException(String message) {
        super(message);
    }
}
