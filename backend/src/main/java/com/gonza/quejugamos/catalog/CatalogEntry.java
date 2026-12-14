package com.gonza.quejugamos.catalog;

import com.gonza.quejugamos.pricing.PriceInfo;
import java.time.LocalDate;
import java.util.List;

/**
 * Ficha de un juego tal como la publica una plataforma, ya normalizada: textos en plano, generos sin ruido
 * y modos derivados.
 *
 * @param kind          GAME, DLC, DEMO, SOFTWARE, MUSIC, VIDEO, ADVERTISING, MOD u OTHER
 * @param releaseDate   null si no esta anunciada o la fecha es imprecisa
 * @param requirements  null si la ficha no trae requisitos
 * @param price         precio en la region configurada; null si es gratis o no se vende
 */
public record CatalogEntry(
        String externalId,
        String name,
        String kind,
        boolean free,
        boolean earlyAccess,
        LocalDate releaseDate,
        String shortDescription,
        String description,
        String coverUrl,
        Integer metacriticScore,
        List<String> genres,
        GameModes modes,
        Requirements requirements,
        PriceInfo price) {

    /** Ficha sin precio (gratis, o una fuente que no lo informa). */
    public CatalogEntry(String externalId, String name, String kind, boolean free, boolean earlyAccess,
            LocalDate releaseDate, String shortDescription, String description, String coverUrl,
            Integer metacriticScore, List<String> genres, GameModes modes, Requirements requirements) {
        this(externalId, name, kind, free, earlyAccess, releaseDate, shortDescription, description, coverUrl,
                metacriticScore, genres, modes, requirements, null);
    }
}
