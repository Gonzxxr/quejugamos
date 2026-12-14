package com.gonza.quejugamos.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ArsConverterTest {

    private static final ArsConverter CONVERTER = new ArsConverter(new BigDecimal("1655"), new BigDecimal("0.21"), Instant.EPOCH);

    @Test
    void appliesTheOfficialRateAndTheTaxes() {
        // Precio real (14 dic 2026): US$ 10 x 1.655 x 1,21 = 20.025,5 -> 20.026
        assertThat(CONVERTER.toArs(1000).orElseThrow().pesos()).isEqualTo(20_026);
        // US$ 4,99 x 1.655 x 1,21 = 9.992,72 -> 9.993
        assertThat(CONVERTER.toArs(499).orElseThrow().pesos()).isEqualTo(9_993);
    }

    @Test
    void severalTaxesAddOverTheSameBaseInsteadOfCompounding() {
        ArsConverter twoTaxes = new ArsConverter(new BigDecimal("1000"), new BigDecimal("0.23"), Instant.EPOCH);
        // US$ 10 x 1.000 x 1,23 = 12.300 (compuesto seria 1,21 x 1,02 = 12.342)
        assertThat(twoTaxes.toArs(1000).orElseThrow().pesos()).isEqualTo(12_300);
    }

    @Test
    void freeIsZeroAndTheRateTravelsWithTheResult() {
        ArsPrice price = CONVERTER.toArs(0).orElseThrow();

        assertThat(price.pesos()).isZero();
        assertThat(price.usdArsRate()).isEqualByComparingTo("1655");
        assertThat(price.totalTaxRate()).isEqualByComparingTo("0.21");
    }

    @Test
    void withoutARateThereIsNoPesoPrice() {
        assertThat(ArsConverter.UNAVAILABLE.available()).isFalse();
        assertThat(ArsConverter.UNAVAILABLE.toArs(499)).isEmpty();
    }
}
