package com.gonza.quejugamos.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ArsConverterTest {

    private static final ArsConverter CONVERTER = new ArsConverter(new BigDecimal("1655"), new BigDecimal("0.53"), Instant.EPOCH);

    @Test
    void appliesTheOfficialRateAndTheTaxesWithoutCompoundingThem() {
        // US$ 4,99 x 1.655 x 1,53 = 12.635,43 -> 12.635
        assertThat(CONVERTER.toArs(499).orElseThrow().pesos()).isEqualTo(12_635);
    }

    @Test
    void isNotTheSameAsCompoundingOverTheCardRate() {
        // Dolar tarjeta (1.655 x 1,30) x 1,23 daria 4,5% mas: esa formula cobra impuesto sobre impuesto.
        long compounded = Math.round(4.99 * 1655 * 1.30 * 1.23);
        assertThat(CONVERTER.toArs(499).orElseThrow().pesos()).isLessThan(compounded);
    }

    @Test
    void freeIsZeroAndTheRateTravelsWithTheResult() {
        ArsPrice price = CONVERTER.toArs(0).orElseThrow();

        assertThat(price.pesos()).isZero();
        assertThat(price.usdArsRate()).isEqualByComparingTo("1655");
        assertThat(price.totalTaxRate()).isEqualByComparingTo("0.53");
    }

    @Test
    void withoutARateThereIsNoPesoPrice() {
        assertThat(ArsConverter.UNAVAILABLE.available()).isFalse();
        assertThat(ArsConverter.UNAVAILABLE.toArs(499)).isEmpty();
    }
}
