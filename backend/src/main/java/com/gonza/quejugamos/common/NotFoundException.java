package com.gonza.quejugamos.common;

public class NotFoundException extends DomainException {

    public NotFoundException(String what, Object id) {
        super(what + " no encontrado: " + id);
    }
}
