package com.gonza.quejugamos.library;

import java.time.Instant;

/**
 * Un juego de la biblioteca de un usuario, tal como lo informa una plataforma.
 *
 * @param externalGameId id del juego en la plataforma (en Steam, el appid)
 * @param lastPlayedAt   null si nunca se jugo
 */
public record OwnedGame(
        String externalGameId,
        String name,
        int playtimeMinutes,
        int playtime2WeeksMinutes,
        Instant lastPlayedAt) {
}
