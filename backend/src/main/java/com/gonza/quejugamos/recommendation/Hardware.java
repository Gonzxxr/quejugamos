package com.gonza.quejugamos.recommendation;

/**
 * La PC de un jugador, en niveles (D-17). Cualquier parte puede faltar (no se reconocio o no se informo).
 *
 * @param gpuLabel la placa para mostrar en los motivos ("RTX 3060")
 */
public record Hardware(Integer gpuTier, String gpuLabel, Integer cpuTier, Integer ramMb) {
}
