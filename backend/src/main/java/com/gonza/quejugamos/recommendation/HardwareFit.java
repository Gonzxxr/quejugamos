package com.gonza.quejugamos.recommendation;

/**
 * Si un juego corre en la PC de un jugador, comparando niveles (D-17). Es una estimacion honesta, no una promesa de
 * fps: por eso hay solo tres respuestas ("corre", "puede andar justo", "no llega") y "no sabemos".
 *
 * <ul>
 *   <li>Placa: al nivel o arriba corre; un nivel abajo, justo; dos o mas, no llega.</li>
 *   <li>Procesador: la escala es mas gruesa, asi que se tolera mas: uno o dos niveles abajo, justo; tres, no llega.</li>
 *   <li>RAM: un poco menos de lo pedido (hasta 25%), justo; mas, no llega.</li>
 *   <li>Manda la peor de las tres. Si el requisito de placa es estimado ("2 GB de video"), como mucho dice "justo".</li>
 * </ul>
 *
 * @param limiting lo que mas limita (para el motivo); null si corre o no se sabe
 */
public record HardwareFit(Fit fit, Part limiting, Hardware hardware, MinSpecs needs) {

    public enum Fit {
        RUNS, TIGHT, NO, UNKNOWN
    }

    public enum Part {
        GPU, CPU, RAM
    }

    public static HardwareFit check(Hardware hw, MinSpecs needs) {
        if (hw == null || needs == null || needs.isEmpty()) {
            return new HardwareFit(Fit.UNKNOWN, null, hw, needs);
        }
        Fit worst = null;
        Part limiting = null;

        if (hw.gpuTier() != null && needs.gpuTier() != null) {
            int diff = hw.gpuTier() - needs.gpuTier();
            Fit f = diff >= 0 ? Fit.RUNS : diff == -1 ? Fit.TIGHT : Fit.NO;
            if (f == Fit.NO && needs.gpuEstimated()) {
                f = Fit.TIGHT;
            }
            worst = f;
            limiting = f == Fit.RUNS ? null : Part.GPU;
        }
        if (hw.cpuTier() != null && needs.cpuTier() != null) {
            int diff = hw.cpuTier() - needs.cpuTier();
            Fit f = diff >= 0 ? Fit.RUNS : diff >= -2 ? Fit.TIGHT : Fit.NO;
            if (worse(f, worst)) {
                worst = f;
                limiting = Part.CPU;
            }
        }
        if (hw.ramMb() != null && needs.ramMb() != null) {
            Fit f = hw.ramMb() >= needs.ramMb() ? Fit.RUNS : hw.ramMb() >= needs.ramMb() * 0.75 ? Fit.TIGHT : Fit.NO;
            if (worse(f, worst)) {
                worst = f;
                limiting = Part.RAM;
            }
        }
        if (worst == null) {
            return new HardwareFit(Fit.UNKNOWN, null, hw, needs);
        }
        return new HardwareFit(worst, worst == Fit.RUNS ? null : limiting, hw, needs);
    }

    private static boolean worse(Fit a, Fit than) {
        return than == null || a.ordinal() > than.ordinal();
    }
}
