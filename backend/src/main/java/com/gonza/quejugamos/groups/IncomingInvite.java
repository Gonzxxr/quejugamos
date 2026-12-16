package com.gonza.quejugamos.groups;

import java.time.Instant;

/** Una invitacion que me llego (D-27). {@code members}: cuantos hay en la sala ahora. */
public record IncomingInvite(long id, long roomId, String code, From from, int members, Instant createdAt) {

    public record From(long userId, String displayName, String avatarUrl) {
    }
}
