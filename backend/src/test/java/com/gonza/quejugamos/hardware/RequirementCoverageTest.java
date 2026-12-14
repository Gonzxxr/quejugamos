package com.gonza.quejugamos.hardware;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Cuantos requisitos reales se reconocen. Muestra de 300 al azar del catalogo (14 dic 2026). El objetivo del plan
 * es reconocer al menos el 80%; el numero exacto queda en el log y en progress.md.
 */
class RequirementCoverageTest {

    private static List<String[]> sample() throws IOException {
        try (InputStream in = RequirementCoverageTest.class.getResourceAsStream("/hardware/requirements-sample.tsv")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .filter(l -> !l.startsWith("#"))
                    .map(l -> l.split("\t", -1))
                    .toList();
        }
    }

    @Test
    void recognizesMostRealRequirements() throws IOException {
        GpuMatcher gpus = GpuMatcher.standard();
        List<String[]> rows = sample();
        List<String> gpuTexts = rows.stream().map(r -> r[0].strip()).filter(s -> !s.isEmpty()).toList();
        List<String> cpuTexts = rows.stream().map(r -> r.length > 1 ? r[1].strip() : "").filter(s -> !s.isEmpty()).toList();

        long gpuOk = gpuTexts.stream().filter(t -> gpus.requirement(t).isPresent()).count();
        long cpuOk = cpuTexts.stream().filter(t -> CpuRating.requirement(t).isPresent()).count();
        double gpuRate = gpuOk / (double) gpuTexts.size();
        double cpuRate = cpuOk / (double) cpuTexts.size();
        System.out.printf("Cobertura GPU: %d de %d (%.1f%%); CPU: %d de %d (%.1f%%)%n",
                gpuOk, gpuTexts.size(), gpuRate * 100, cpuOk, cpuTexts.size(), cpuRate * 100);
        gpuTexts.stream().filter(t -> gpus.requirement(t).isEmpty()).limit(40).forEach(t -> System.out.println("  GPU sin reconocer: " + t));
        cpuTexts.stream().filter(t -> CpuRating.requirement(t).isEmpty()).limit(25).forEach(t -> System.out.println("  CPU sin reconocer: " + t));

        assertThat(gpuRate).isGreaterThanOrEqualTo(0.80);
        assertThat(cpuRate).isGreaterThanOrEqualTo(0.80);
    }
}
