package com.gonza.quejugamos.pricing;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Guarda el precio actual y, si cambio, una fila en el historial (asi quedan registradas las ofertas). */
@Component
public class PriceStore {

    private final JdbcClient jdbc;

    public PriceStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void apply(long gameId, String region, PriceLookup lookup) {
        if (lookup.status() != PriceLookup.Status.PRICED) {
            // Gratis o no a la venta: no hay precio que mostrar ni comparar con el presupuesto.
            jdbc.sql("DELETE FROM price_current WHERE game_id = :g AND region = :r")
                    .param("g", gameId).param("r", region).update();
            return;
        }
        PriceInfo p = lookup.price();
        boolean changed = jdbc.sql("""
                SELECT NOT EXISTS (SELECT 1 FROM price_current
                    WHERE game_id = :g AND region = :r AND final_usd_cents = :f AND discount_percent = :d)
                """)
                .param("g", gameId).param("r", region).param("f", p.finalUsdCents()).param("d", p.discountPercent())
                .query(Boolean.class).single();
        jdbc.sql("""
                INSERT INTO price_current (game_id, region, final_usd_cents, initial_usd_cents, discount_percent, updated_at)
                VALUES (:g, :r, :f, :i, :d, now())
                ON CONFLICT (game_id, region) DO UPDATE SET
                    final_usd_cents = EXCLUDED.final_usd_cents, initial_usd_cents = EXCLUDED.initial_usd_cents,
                    discount_percent = EXCLUDED.discount_percent, updated_at = now()
                """)
                .param("g", gameId).param("r", region).param("f", p.finalUsdCents())
                .param("i", p.initialUsdCents()).param("d", p.discountPercent())
                .update();
        if (changed) {
            jdbc.sql("""
                    INSERT INTO price_history (game_id, region, final_usd_cents, discount_percent)
                    VALUES (:g, :r, :f, :d)
                    """)
                    .param("g", gameId).param("r", region).param("f", p.finalUsdCents()).param("d", p.discountPercent())
                    .update();
        }
    }
}
