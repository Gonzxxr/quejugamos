package com.gonza.quejugamos.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.Random;
import org.junit.jupiter.api.Test;

class EmbeddingDotTest {

    private static double simpleDot(float[] a, float[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) {
            s += a[i] * b[i];
        }
        return s;
    }

    @Test
    void theFastDotGivesTheSameAsTheSimpleSumUpToRounding() {
        Random random = new Random(18);
        // 384 es el largo de bge-small; los otros prueban el resto cuando no es multiplo de 4.
        for (int dim : new int[] {1, 2, 3, 5, 384, 387}) {
            float[] a = new float[dim];
            float[] flat = new float[dim * 3];
            for (int i = 0; i < dim; i++) {
                a[i] = (float) random.nextGaussian();
            }
            for (int i = 0; i < flat.length; i++) {
                flat[i] = (float) random.nextGaussian();
            }
            for (int row = 0; row < 3; row++) {
                float[] b = java.util.Arrays.copyOfRange(flat, row * dim, (row + 1) * dim);
                assertThat(EmbeddingTaste.dot(a, flat, row * dim, dim)).isCloseTo(simpleDot(a, b), within(1e-9));
            }
        }
    }
}
