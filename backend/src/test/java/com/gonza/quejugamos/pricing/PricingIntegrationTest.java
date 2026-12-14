package com.gonza.quejugamos.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gonza.quejugamos.support.IntegrationTestBase;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class PricingIntegrationTest extends IntegrationTestBase {

    @Autowired
    PriceService prices;

    @Autowired
    PriceStore store;

    private long game() {
        return jdbc.queryForObject("INSERT INTO game (name) VALUES ('g') RETURNING id", Long.class);
    }

    @Test
    void onlyIvaIsInForce() {
        // Verificado por Gonza el 14 dic 2026: US$ 10 con cualquier tarjeta = $ 20.026 con el oficial a 1.655 (x 1,21).
        assertThat(jdbc.queryForList("SELECT name FROM tax_rule WHERE region = 'AR' AND applies_to IS NULL", String.class))
                .containsExactly("IVA servicios digitales");
    }

    @Test
    void tenDollarsCostWhatGonzaPaidWithHisCard() {
        prices.recordRate("test", new BigDecimal("1655"));

        assertThat(prices.converter().toArs(1000).orElseThrow().pesos()).isEqualTo(20_026);
    }

    @Test
    void theConverterUsesTheLatestRateAndTheTaxesInForce() {
        prices.recordRate("test", new BigDecimal("1500"));
        prices.recordRate("test", new BigDecimal("1655"));

        ArsConverter c = prices.converter();

        assertThat(c.usdArsRate()).isEqualByComparingTo("1655");
        assertThat(c.totalTaxRate()).isEqualByComparingTo("0.21");
    }

    @Test
    void onlyTaxesInForceTodayApply() {
        prices.recordRate("test", new BigDecimal("1000"));
        // Las reglas sembradas por la migracion no se limpian entre tests: este test agrega las suyas y las borra.
        jdbc.update("INSERT INTO tax_rule (region, jurisdiction, name, rate, applies_from, applies_to) "
                + "VALUES ('AR', 'AR', 'Vencido', 0.10, DATE '2020-01-01', DATE '2021-01-01'), "
                + "('AR', 'AR', 'Futuro', 0.10, DATE '2099-01-01', NULL), "
                + "('BR', 'BR', 'Otra region', 0.10, DATE '2020-01-01', NULL)");
        try {
            assertThat(prices.converter().totalTaxRate()).isEqualByComparingTo("0.21");
        } finally {
            jdbc.update("DELETE FROM tax_rule WHERE name IN ('Vencido', 'Futuro', 'Otra region')");
        }
    }

    @Test
    void withoutAnyRateTheConverterIsUnavailable() {
        assertThat(prices.converter().available()).isFalse();
    }

    @Test
    void theSameRateIsNotStoredTwice() {
        assertThat(prices.recordRate("test", new BigDecimal("1655"))).isTrue();
        assertThat(prices.recordRate("test", new BigDecimal("1655.00"))).isFalse();
        assertThat(prices.recordRate("test", new BigDecimal("1660"))).isTrue();
        assertThatThrownBy(() -> prices.recordRate("test", BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aPriceIsStoredAndOnlyChangesGoToTheHistory() {
        long g = game();

        store.apply(g, "AR", PriceLookup.priced(new PriceInfo(999, 999, 0)));
        store.apply(g, "AR", PriceLookup.priced(new PriceInfo(999, 999, 0)));
        store.apply(g, "AR", PriceLookup.priced(new PriceInfo(499, 999, 50)));

        assertThat(jdbc.queryForObject("SELECT final_usd_cents FROM price_current", Integer.class)).isEqualTo(499);
        assertThat(jdbc.queryForObject("SELECT discount_percent FROM price_current", Integer.class)).isEqualTo(50);
        assertThat(jdbc.queryForList("SELECT final_usd_cents FROM price_history ORDER BY observed_at", Integer.class))
                .containsExactly(999, 499);
    }

    @Test
    void aGameThatBecomesFreeLosesItsPrice() {
        long g = game();
        store.apply(g, "AR", PriceLookup.priced(new PriceInfo(999, 999, 0)));

        store.apply(g, "AR", PriceLookup.noPrice());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM price_current", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM price_history", Integer.class)).isEqualTo(1);
    }
}
