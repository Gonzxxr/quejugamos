package com.gonza.quejugamos.groups;

import java.util.List;

/**
 * "Gente para invitar" a una sala (D-27).
 *
 * @param steamFriendsPrivate si mi lista de amigos de Steam es privada: entonces solo aparecen mis amigos que la
 *                            tienen publica, y la app lo explica
 */
public record Invitables(List<Person> people, boolean steamFriendsPrivate) {

    /**
     * @param playedTogether compartieron una sala o una recomendacion de grupo
     * @param steamFriend    son amigos en Steam
     * @param invited        ya tiene una invitacion pendiente a esta sala
     */
    public record Person(long userId, String displayName, String avatarUrl, boolean playedTogether, boolean steamFriend,
            boolean invited) {
    }
}
