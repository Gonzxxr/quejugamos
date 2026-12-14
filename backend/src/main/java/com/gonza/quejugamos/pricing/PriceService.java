package com.gonza.quejugamos.pricing;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class PriceService {

    static final String PAIR = "USD_ARS";

    private final JdbcClient jdbc;
    private final PricingProperties properties;
    private final Clock clock;

    public PriceService(JdbcClient jdbc, PricingProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    /** Convertidor con la ultima cotizacion y los impuestos vigentes hoy en la region configurada. */
    public ArsConverter converter() {
        var rate = jdbc.sql("SELECT rate, observed_at FROM fx_rate WHERE pair = :p ORDER BY observed_at DESC, id DESC LIMIT 1")
                .param("p", PAIR)
                .query((rs, i) -> new RateRow(rs.getBigDecimal("rate"), rs.getTimestamp("observed_at").toInstant()))
                .optional();
        if (rate.isEmpty()) {
            return ArsConverter.UNAVAILABLE;
        }
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        BigDecimal taxes = jdbc.sql("""
                SELECT COALESCE(sum(rate), 0) FROM tax_rule
                WHERE region = :r AND applies_from <= :d AND (applies_to IS NULL OR applies_to > :d)
                """)
                .param("r", properties.region()).param("d", Date.valueOf(today))
                .query(BigDecimal.class).single();
        return new ArsConverter(rate.get().rate(), taxes, rate.get().observedAt());
    }

    private record RateRow(BigDecimal rate, Instant observedAt) {
    }

    /** Guarda la cotizacion si cambio respecto de la ultima. @return true si guardo una nueva */
    public boolean recordRate(String source, BigDecimal rate) {
        if (rate == null || rate.signum() <= 0) {
            throw new IllegalArgumentException("Cotizacion invalida: " + rate);
        }
        Boolean same = jdbc.sql("""
                SELECT COALESCE((SELECT rate = :rate FROM fx_rate WHERE pair = :p ORDER BY observed_at DESC, id DESC LIMIT 1), false)
                """).param("rate", rate).param("p", PAIR).query(Boolean.class).single();
        if (same) {
            return false;
        }
        jdbc.sql("INSERT INTO fx_rate (source, pair, rate) VALUES (:s, :p, :r)")
                .param("s", source).param("p", PAIR).param("r", rate).update();
        return true;
    }
}
