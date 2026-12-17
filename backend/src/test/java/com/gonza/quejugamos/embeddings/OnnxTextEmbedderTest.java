package com.gonza.quejugamos.embeddings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Corre solo si el modelo esta bajado (scripts/descargar-modelo.sh): son 90 a 130 MB que no se commitean. */
class OnnxTextEmbedderTest {

    static final Path MODELS = Path.of(System.getProperty("user.home"), ".local/share/quejugamos/models");

    @ParameterizedTest
    @CsvSource({"bge-small-en-v1.5,CLS", "all-MiniLM-L6-v2,MEAN"})
    void similarGamesAreCloserThanUnrelatedOnes(String model, OnnxTextEmbedder.Pooling pooling) {
        Path dir = MODELS.resolve(model);
        assumeTrue(Files.exists(dir.resolve("model.onnx")), "falta el modelo " + model);

        try (OnnxTextEmbedder embedder = new OnnxTextEmbedder(model, dir, pooling, 256)) {
            List<float[]> v = embedder.embed(List.of(
                    "Roguelike bullet hell: survive waves of monsters and pick upgrades.",
                    "An arena shooter roguelite where you fight endless enemy hordes and choose power-ups.",
                    "A relaxing farming simulator: plant crops, raise animals and decorate your cabin."));

            assertThat(norm(v.get(0))).isCloseTo(1.0, org.assertj.core.data.Offset.offset(1e-4));
            assertThat(dot(v.get(0), v.get(1))).isGreaterThan(dot(v.get(0), v.get(2)) + 0.05);
        }
    }

    @ParameterizedTest
    @CsvSource({"bge-small-en-v1.5,CLS"})
    void theSameTextGivesTheSameVectorWhateverItsBatch(String model, OnnxTextEmbedder.Pooling pooling) {
        Path dir = MODELS.resolve(model);
        assumeTrue(Files.exists(dir.resolve("model.onnx")), "falta el modelo " + model);

        try (OnnxTextEmbedder embedder = new OnnxTextEmbedder(model, dir, pooling, 256)) {
            float[] alone = embedder.embed(List.of("Co-op survival game")).get(0);
            // Con otro texto mas largo en el lote, este se rellena con ceros: el resultado no tiene que cambiar.
            float[] padded = embedder.embed(List.of("Co-op survival game",
                    "A very long description that makes the other text in the batch need padding to match its length."))
                    .get(0);

            assertThat(dot(alone, padded)).isGreaterThan(0.999);
        }
    }

    static double dot(float[] a, float[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) {
            s += a[i] * b[i];
        }
        return s;
    }

    static double norm(float[] a) {
        return Math.sqrt(dot(a, a));
    }
}
