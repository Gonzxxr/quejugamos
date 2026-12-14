package com.gonza.quejugamos.support;

import java.math.BigDecimal;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Carga juegos ya enriquecidos, bibliotecas, precios y cotizacion para los tests del recomendador. Por defecto
 * un juego es popular (1 millon de duenos) y bien valorado (95% de 10.000), asi entra como candidato.
 */
public final class CatalogSeeder {

    private final JdbcTemplate jdbc;

    public CatalogSeeder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @param modes "single", "multi", "coop" (online) o "pvp" (online), separados por coma */
    public long game(String name, boolean free, String modes, String... genres) {
        long id = jdbc.queryForObject("""
                INSERT INTO game (name, is_free, kind, enrichment_status, enriched_at, owners_estimate,
                                  positive_reviews, negative_reviews)
                VALUES (?, ?, 'GAME', 'ENRICHED', now(), 1000000, 9500, 500) RETURNING id
                """, Long.class, name, free);
        boolean single = modes.contains("single");
        boolean coop = modes.contains("coop");
        boolean pvp = modes.contains("pvp");
        boolean multi = modes.contains("multi") || coop || pvp;
        jdbc.update("""
                INSERT INTO game_mode (game_id, singleplayer, multiplayer, coop, coop_online, pvp, pvp_online)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, single, multi, coop, coop, pvp, pvp);
        for (String genre : genres) {
            jdbc.update("INSERT INTO game_genre (game_id, genre_id) VALUES (?, ?)", id, idOf("genre", genre));
        }
        return id;
    }

    /** Tags de mas a menos votados (1000, 800, 600...). */
    public CatalogSeeder tags(long gameId, String... tags) {
        for (int i = 0; i < tags.length; i++) {
            jdbc.update("INSERT INTO game_tag (game_id, tag_id, votes) VALUES (?, ?, ?)", gameId, idOf("tag", tags[i]), 1000 - i * 200);
        }
        return this;
    }

    public CatalogSeeder price(long gameId, int usdCents, int discountPercent) {
        jdbc.update("""
                INSERT INTO price_current (game_id, region, final_usd_cents, initial_usd_cents, discount_percent)
                VALUES (?, 'AR', ?, ?, ?)
                """, gameId, usdCents, usdCents, discountPercent);
        return this;
    }

    /** Requisitos minimos como los trae la tienda (texto); los niveles los calcula RequirementTiers. */
    public CatalogSeeder requirements(long gameId, String gpuText, String cpuText, Integer ramMb) {
        jdbc.update("""
                INSERT INTO game_requirements (game_id, min_gpu_text, min_cpu_text, min_ram_mb) VALUES (?, ?, ?, ?)
                ON CONFLICT (game_id) DO UPDATE SET min_gpu_text = EXCLUDED.min_gpu_text,
                    min_cpu_text = EXCLUDED.min_cpu_text, min_ram_mb = EXCLUDED.min_ram_mb, tiers_version = NULL
                """, gameId, gpuText, cpuText, ramMb);
        return this;
    }

    public CatalogSeeder reviews(long gameId, int positive, int negative) {
        jdbc.update("UPDATE game SET positive_reviews = ?, negative_reviews = ? WHERE id = ?", positive, negative, gameId);
        return this;
    }

    public CatalogSeeder owners(long gameId, long owners) {
        jdbc.update("UPDATE game SET owners_estimate = ? WHERE id = ?", owners, gameId);
        return this;
    }

    public void owns(long userId, long gameId, int hours) {
        ownsMinutes(userId, gameId, hours * 60);
    }

    public void ownsMinutes(long userId, long gameId, int minutes) {
        jdbc.update("INSERT INTO library_entry (user_id, game_id, playtime_minutes) VALUES (?, ?, ?)", userId, gameId, minutes);
    }

    /** Cotizacion oficial USD a ARS. */
    public void usdArs(String rate) {
        jdbc.update("INSERT INTO fx_rate (source, pair, rate) VALUES ('test', 'USD_ARS', ?)", new BigDecimal(rate));
    }

    public void refreshPopularity() {
        jdbc.execute("REFRESH MATERIALIZED VIEW game_popularity");
    }

    private long idOf(String table, String name) {
        return jdbc.queryForObject("INSERT INTO " + table + " (name) VALUES (?) ON CONFLICT (name) DO UPDATE SET name = EXCLUDED.name RETURNING id",
                Long.class, name);
    }
}
