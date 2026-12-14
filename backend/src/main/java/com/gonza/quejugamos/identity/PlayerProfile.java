package com.gonza.quejugamos.identity;

/**
 * Nombre y avatar publicos de una cuenta en su plataforma.
 *
 * @param avatarUrl null si no hay o no viene de un dominio confiable
 */
public record PlayerProfile(String displayName, String avatarUrl) {
}
