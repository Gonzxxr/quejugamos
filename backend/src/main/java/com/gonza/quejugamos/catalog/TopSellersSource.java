package com.gonza.quejugamos.catalog;

import java.util.List;

/** De donde salen los juegos que se suman al catalogo aunque nadie los tenga. Hoy, los mas vendidos de Steam (D-49). */
public interface TopSellersSource {

    /** Una pagina del listado, de mas a menos vendido. Pagina 0 = los primeros; vacia si el listado ya termino. */
    List<ListedGame> topSellers(int page);
}
