package com.gonza.quejugamos.recommendation;

/**
 * Lo minimo que pide un juego, en niveles (D-17). Cualquier parte puede faltar.
 *
 * @param gpuLabel     la placa que pide, para mostrar ("GTX 960" o "Placa con 2 GB")
 * @param gpuEstimated true si el requisito no nombra un modelo y el nivel es una estimacion
 */
public record MinSpecs(Integer gpuTier, String gpuLabel, boolean gpuEstimated, Integer cpuTier, Integer ramMb) {

    public boolean isEmpty() {
        return gpuTier == null && cpuTier == null && ramMb == null;
    }
}
