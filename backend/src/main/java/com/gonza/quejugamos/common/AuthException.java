package com.gonza.quejugamos.common;

/** Fallo de autenticacion: credencial, codigo o token invalido, vencido o ya usado. */
public class AuthException extends DomainException {

    public AuthException(String message) {
        super(message);
    }
}
