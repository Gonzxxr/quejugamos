package com.gonza.quejugamos.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.recommendation.HardwareFit.Fit;
import org.junit.jupiter.api.Test;

class HardwareFitTest {

    /** RTX 3060 (nivel 10), Ryzen 5 5600 (8), 16 GB. */
    static final Hardware GAMER = new Hardware(10, "RTX 3060", 8, 16384);
    /** GTX 960 (6), i5-4460 (4), 8 GB. */
    static final Hardware OLD_PC = new Hardware(6, "GTX 960", 4, 8192);

    private static MinSpecs needs(Integer gpu, Integer cpu, Integer ramMb) {
        return new MinSpecs(gpu, gpu == null ? null : "GTX " + gpu, false, cpu, ramMb);
    }

    @Test
    void runsWhenThePcReachesTheMinimum() {
        assertThat(HardwareFit.check(GAMER, needs(8, 5, 8192)).fit()).isEqualTo(Fit.RUNS);
        assertThat(HardwareFit.check(OLD_PC, needs(6, 4, 8192)).fit()).isEqualTo(Fit.RUNS);
    }

    @Test
    void oneLevelBelowIsTight() {
        assertThat(HardwareFit.check(OLD_PC, needs(7, 4, 8192)).fit()).isEqualTo(Fit.TIGHT);
    }

    @Test
    void twoLevelsBelowDoesNotReach() {
        assertThat(HardwareFit.check(OLD_PC, needs(8, 4, 8192)).fit()).isEqualTo(Fit.NO);
    }

    @Test
    void theCpuIsMoreTolerantThanTheGpu() {
        assertThat(HardwareFit.check(OLD_PC, needs(6, 6, null)).fit()).isEqualTo(Fit.TIGHT);
        assertThat(HardwareFit.check(OLD_PC, needs(6, 7, null)).fit()).isEqualTo(Fit.NO);
    }

    @Test
    void ramShortByLittleIsTightAndByALotDoesNotReach() {
        assertThat(HardwareFit.check(OLD_PC, needs(null, null, 10240)).fit()).isEqualTo(Fit.TIGHT);
        assertThat(HardwareFit.check(OLD_PC, needs(null, null, 16384)).fit()).isEqualTo(Fit.NO);
    }

    @Test
    void theWorstPartDecides() {
        HardwareFit f = HardwareFit.check(GAMER, needs(8, 5, 32768));
        assertThat(f.fit()).isEqualTo(Fit.NO);
        assertThat(f.limiting()).isEqualTo(HardwareFit.Part.RAM);
    }

    @Test
    void withoutThePcOrTheRequirementsWeDoNotKnow() {
        assertThat(HardwareFit.check(null, needs(8, 5, 8192)).fit()).isEqualTo(Fit.UNKNOWN);
        assertThat(HardwareFit.check(GAMER, null).fit()).isEqualTo(Fit.UNKNOWN);
        assertThat(HardwareFit.check(GAMER, needs(null, null, null)).fit()).isEqualTo(Fit.UNKNOWN);
        assertThat(HardwareFit.check(new Hardware(null, null, null, null), needs(8, 5, 8192)).fit()).isEqualTo(Fit.UNKNOWN);
    }

    @Test
    void anEstimatedRequirementNeverSaysItDoesNotReach() {
        // "2 GB de video" no dice que placa: como mucho, puede andar justo.
        MinSpecs estimated = new MinSpecs(9, "Placa con 8 GB", true, null, null);
        assertThat(HardwareFit.check(OLD_PC, estimated).fit()).isEqualTo(Fit.TIGHT);
    }
}
