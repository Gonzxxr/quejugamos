package com.gonza.quejugamos.catalog;

import java.util.Optional;

/** Fuente de popularidad y tags de la comunidad. Hoy SteamSpy (no oficial); detras de esta interfaz para poder cambiarla. */
public interface PopularitySource {

    /** Tags, resenas y duenos de un juego; vacio si la fuente no lo conoce. */
    Optional<GameTags> details(String externalId);
}
