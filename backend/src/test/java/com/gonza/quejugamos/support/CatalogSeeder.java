package com.gonza.quejugamos.support;

import org.springframework.jdbc.core.JdbcTemplate;

/** Carga juegos ya enriquecidos y bibliotecas para los tests del recomendador. */
public final class CatalogSeeder {

    private final JdbcTemplate jdbc;

    public CatalogSeeder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @param modes "single", "multi", "coop" (online) o "pvp" (online), separados por coma */
    public long game(String name, boolean free, String modes, String... genres) {
        long id = jdbc.queryForObject("""
                INSERT INTO game (name, is_free, kind, enrichment_status, enriched_at)
                VALUES (?, ?, 'GAME', 'ENRICHED', now()) RETURNING id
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
            long genreId = jdbc.queryForObject("""
                    INSERT INTO genre (name) VALUES (?) ON CONFLICT (name) DO UPDATE SET name = EXCLUDED.name RETURNING id
                    """, Long.class, genre);
            jdbc.update("INSERT INTO game_genre (game_id, genre_id) VALUES (?, ?)", id, genreId);
        }
        return id;
    }

    public void owns(long userId, long gameId, int hours) {
        jdbc.update("INSERT INTO library_entry (user_id, game_id, playtime_minutes) VALUES (?, ?, ?)", userId, gameId, hours * 60);
    }

    public void refreshPopularity() {
        jdbc.execute("REFRESH MATERIALIZED VIEW game_popularity");
    }
}
