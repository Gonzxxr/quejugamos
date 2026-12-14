package com.gonza.quejugamos.groups;

import java.time.Instant;
import java.util.List;

/**
 * Lo que ve un integrante de la sala. La app lo consulta cada pocos segundos: tiene que ser liviano (el resultado
 * completo de la recomendacion se pide aparte, solo cuando {@code latest.id} cambia).
 *
 * @param latest la ultima recomendacion de la sala; null si todavia nadie pidio
 */
public record RoomView(long id, String code, long ownerId, Instant expiresAt, List<Member> members, Latest latest) {

    public record Member(long userId, String displayName, String avatarUrl) {
    }

    /** @param chosen el juego que eligieron con "¡Jugamos este!"; null si todavia no eligieron */
    public record Latest(long id, String requestedBy, Instant createdAt, Chosen chosen) {
    }

    public record Chosen(long gameId, String name, String chosenBy, Instant chosenAt) {
    }
}
