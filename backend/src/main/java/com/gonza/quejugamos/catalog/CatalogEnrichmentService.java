package com.gonza.quejugamos.catalog;

import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.hardware.RequirementTiers;
import com.gonza.quejugamos.pricing.PriceLookup;
import com.gonza.quejugamos.pricing.PriceStore;
import com.gonza.quejugamos.pricing.PricingProperties;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Guarda en la base la ficha que trajo una plataforma. Es idempotente: aplicar dos veces lo mismo no cambia nada. */
@Service
public class CatalogEnrichmentService {

    private final JdbcClient jdbc;
    private final PriceStore prices;
    private final PricingProperties pricing;
    private final RequirementTiers tiers;

    public CatalogEnrichmentService(JdbcClient jdbc, PriceStore prices, PricingProperties pricing, RequirementTiers tiers) {
        this.jdbc = jdbc;
        this.prices = prices;
        this.pricing = pricing;
        this.tiers = tiers;
    }

    /**
     * @param entry la ficha, o vacio si la plataforma no tiene ese juego (queda marcado UNAVAILABLE)
     */
    @Transactional
    public void apply(long gameId, Optional<CatalogEntry> entry) {
        Boolean exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM game WHERE id = :id)")
                .param("id", gameId).query(Boolean.class).single();
        if (!exists) {
            throw new NotFoundException("Juego", gameId);
        }
        if (entry.isEmpty()) {
            jdbc.sql("""
                    UPDATE game SET enrichment_status = 'UNAVAILABLE', enriched_at = now(), updated_at = now()
                    WHERE id = :id
                    """).param("id", gameId).update();
            return;
        }
        CatalogEntry e = entry.get();
        updateGame(gameId, e);
        replaceGenres(gameId, e);
        upsertModes(gameId, e.modes());
        upsertRequirements(gameId, e.requirements());
        prices.apply(gameId, pricing.region(),
                e.price() == null ? PriceLookup.noPrice() : PriceLookup.priced(e.price()));
    }

    private void updateGame(long gameId, CatalogEntry e) {
        jdbc.sql("""
                UPDATE game SET
                    name = COALESCE(:name, name),
                    kind = :kind,
                    is_free = :free,
                    early_access = :earlyAccess,
                    release_date = :releaseDate,
                    short_description = :shortDescription,
                    description = :description,
                    cover_url = :coverUrl,
                    metacritic_score = :metacritic,
                    enrichment_status = 'ENRICHED',
                    enriched_at = now(),
                    updated_at = now()
                WHERE id = :id
                """)
                .param("id", gameId)
                .param("name", blankToNull(e.name()) == null ? null : truncate(e.name(), 300))
                .param("kind", e.kind())
                .param("free", e.free())
                .param("earlyAccess", e.earlyAccess())
                .param("releaseDate", e.releaseDate())
                .param("shortDescription", blankToNull(e.shortDescription()))
                .param("description", blankToNull(e.description()))
                .param("coverUrl", blankToNull(e.coverUrl()))
                .param("metacritic", e.metacriticScore())
                .update();
    }

    private void replaceGenres(long gameId, CatalogEntry e) {
        jdbc.sql("DELETE FROM game_genre WHERE game_id = :id").param("id", gameId).update();
        for (String genre : e.genres()) {
            // ON CONFLICT DO UPDATE (y no DO NOTHING) para que RETURNING devuelva el id tambien si ya existia.
            long genreId = jdbc.sql("""
                    INSERT INTO genre (name) VALUES (:name)
                    ON CONFLICT (name) DO UPDATE SET name = EXCLUDED.name
                    RETURNING id
                    """).param("name", truncate(genre, 100)).query(Long.class).single();
            jdbc.sql("INSERT INTO game_genre (game_id, genre_id) VALUES (:g, :ge) ON CONFLICT DO NOTHING")
                    .param("g", gameId).param("ge", genreId).update();
        }
    }

    private void upsertModes(long gameId, GameModes m) {
        jdbc.sql("""
                INSERT INTO game_mode (game_id, singleplayer, multiplayer, coop, coop_online, coop_local, pvp, pvp_online, pvp_local, vr_only)
                VALUES (:id, :sp, :mp, :coop, :coopOn, :coopLoc, :pvp, :pvpOn, :pvpLoc, :vrOnly)
                ON CONFLICT (game_id) DO UPDATE SET
                    singleplayer = EXCLUDED.singleplayer, multiplayer = EXCLUDED.multiplayer, coop = EXCLUDED.coop,
                    coop_online = EXCLUDED.coop_online, coop_local = EXCLUDED.coop_local, pvp = EXCLUDED.pvp,
                    pvp_online = EXCLUDED.pvp_online, pvp_local = EXCLUDED.pvp_local, vr_only = EXCLUDED.vr_only
                """)
                .param("id", gameId).param("sp", m.singleplayer()).param("mp", m.multiplayer())
                .param("coop", m.coop()).param("coopOn", m.coopOnline()).param("coopLoc", m.coopLocal())
                .param("pvp", m.pvp()).param("pvpOn", m.pvpOnline()).param("pvpLoc", m.pvpLocal())
                .param("vrOnly", m.vrOnly())
                .update();
    }

    private void upsertRequirements(long gameId, Requirements r) {
        if (r == null) {
            // La ficha nueva no trae requisitos: no se deja un dato viejo que ya no corresponde.
            jdbc.sql("DELETE FROM game_requirements WHERE game_id = :id").param("id", gameId).update();
            return;
        }
        jdbc.sql("""
                INSERT INTO game_requirements
                    (game_id, min_ram_mb, min_storage_mb, min_cpu_text, min_gpu_text, min_os_text, raw_minimum, raw_recommended)
                VALUES (:id, :ram, :storage, :cpu, :gpu, :os, :rawMin, :rawRec)
                ON CONFLICT (game_id) DO UPDATE SET
                    min_ram_mb = EXCLUDED.min_ram_mb, min_storage_mb = EXCLUDED.min_storage_mb,
                    min_cpu_text = EXCLUDED.min_cpu_text, min_gpu_text = EXCLUDED.min_gpu_text,
                    min_os_text = EXCLUDED.min_os_text, raw_minimum = EXCLUDED.raw_minimum,
                    raw_recommended = EXCLUDED.raw_recommended
                """)
                .param("id", gameId).param("ram", r.ramMb()).param("storage", r.storageMb())
                .param("cpu", r.cpuText()).param("gpu", r.gpuText()).param("os", r.osText())
                .param("rawMin", r.rawMinimum()).param("rawRec", r.rawRecommended())
                .update();
        tiers.update(gameId, r.gpuText(), r.cpuText());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
