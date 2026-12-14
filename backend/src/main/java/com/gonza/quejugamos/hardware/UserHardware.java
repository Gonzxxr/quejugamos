package com.gonza.quejugamos.hardware;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * La PC de un usuario tal como la informo, y lo que entendemos de ella con la tabla actual.
 *
 * @param gpuRaw        los nombres de placa que informo la PC (puede haber integrada y dedicada)
 * @param gpuManualName placa elegida a mano de la tabla, si la deteccion se equivoco; null si no
 */
public record UserHardware(List<String> gpuRaw, String gpuManualName, String cpuRaw, Integer ramMb) {

    public UserHardware {
        gpuRaw = gpuRaw == null ? List.of() : List.copyOf(gpuRaw);
    }

    /** La placa que cuenta: la elegida a mano o, si no, la mejor de las detectadas. */
    public Optional<GpuModel> gpu(GpuMatcher matcher) {
        if (gpuManualName != null) {
            Optional<GpuModel> manual = matcher.byName(gpuManualName);
            if (manual.isPresent()) {
                return manual;
            }
        }
        return matcher.best(gpuRaw);
    }

    public OptionalInt cpuTier() {
        return cpuRaw == null ? OptionalInt.empty() : CpuRating.ofDetected(cpuRaw);
    }
}
