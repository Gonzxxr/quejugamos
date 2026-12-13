package com.gonza.quejugamos.library;

import com.gonza.quejugamos.identity.ProfileVisibility;
import java.util.List;

/** Resultado de pedirle una biblioteca a una plataforma. Si el perfil es privado, {@code games} viene vacio. */
public record LibraryFetchResult(ProfileVisibility visibility, List<OwnedGame> games) {

    public static LibraryFetchResult privateProfile() {
        return new LibraryFetchResult(ProfileVisibility.PRIVATE, List.of());
    }

    public static LibraryFetchResult publicProfile(List<OwnedGame> games) {
        return new LibraryFetchResult(ProfileVisibility.PUBLIC, List.copyOf(games));
    }
}
