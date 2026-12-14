package com.gonza.quejugamos.catalog;

/**
 * Requisitos de PC de un juego. Todo es opcional: las fichas de la tienda son muy irregulares.
 *
 * @param ramMb      memoria minima en MB
 * @param storageMb  espacio minimo en disco en MB
 * @param rawMinimum texto limpio de los requisitos minimos tal como los publica la tienda
 */
public record Requirements(
        Integer ramMb,
        Integer storageMb,
        String cpuText,
        String gpuText,
        String osText,
        String rawMinimum,
        String rawRecommended) {
}
