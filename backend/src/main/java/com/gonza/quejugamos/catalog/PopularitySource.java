package com.gonza.quejugamos.catalog;

import java.util.List;
import java.util.Optional;

/** Fuente de popularidad y tags de la comunidad. Hoy SteamSpy (no oficial); detras de esta interfaz para poder cambiarla. */
public interface PopularitySource {

    /** Una pagina del listado de juegos, de mas a menos duenos. Pagina 0 = los mas populares. */
    List<PopularGame> topByOwners(int page);

    /** Tags, resenas y duenos de un juego; vacio si la fuente no lo conoce. */
    Optional<GameTags> details(String externalId);
}
