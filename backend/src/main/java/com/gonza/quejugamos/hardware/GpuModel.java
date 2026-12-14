package com.gonza.quejugamos.hardware;

/**
 * Una placa (o un grupo de placas equivalentes) de la tabla curada.
 *
 * @param tier nivel de rendimiento para juegos, de 1 (integrada muy vieja) a 12 (gama alta actual); 8 = GTX 1060 6 GB
 */
public record GpuModel(int tier, String vendor, String name) {
}
