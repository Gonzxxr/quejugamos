package com.gonza.quejugamos.groups;

import java.time.Instant;
import java.util.List;

/**
 * Lo que ve un integrante de la sala. La app lo consulta cada pocos segundos: tiene que ser liviano (el resultado
 * completo de la recomendacion se pide aparte, solo cuando {@code latest.id} cambia).
 *
 * @param latest la ultima recomendacion de la sala; null si todavia nadie pidio
 * @param filters los filtros de la sala; null si nadie los toco (D-47)
 */
public record RoomView(long id, String code, long ownerId, Instant expiresAt, List<Member> members, Latest latest,
        SharedFilters filters) {

    public record Member(long userId, String displayName, String avatarUrl) {
    }

    /** @param chosen el juego que eligieron con "¡Jugamos este!"; null si todavia no eligieron */
    public record Latest(long id, String requestedBy, Instant createdAt, Chosen chosen) {
    }

    /**
     * @param version     sube con cada cambio
     * @param changedById quien los cambio por ultima vez; null si borro su cuenta
     */
    public record SharedFilters(int version, Long changedById, String changedBy, RoomFilters values) {
    }

    public record Chosen(long gameId, String name, String chosenBy, Instant chosenAt) {
    }
}
