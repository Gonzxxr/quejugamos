package com.gonza.quejugamos.groups;

import java.time.Instant;
import java.util.List;

public record RoomView(long id, String code, long ownerId, boolean freeOnly, Instant expiresAt, List<Member> members) {

    public record Member(long userId, String displayName) {
    }
}
