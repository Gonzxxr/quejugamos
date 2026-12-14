package com.gonza.quejugamos.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class CatalogEnrichmentServiceTest extends IntegrationTestBase {

    @Autowired
    CatalogEnrichmentService service;

    private long game(String name) {
        return jdbc.queryForObject("INSERT INTO game (name) VALUES (?) RETURNING id", Long.class, name);
    }

    private static CatalogEntry entry() {
        return new CatalogEntry(
                "730", "Counter-Strike 2", "GAME", true, false, LocalDate.of(2012, 8, 21),
                "Corta", "Descripcion larga", "https://cdn/cover.jpg", 83, List.of("Action", "Indie"),
                new GameModes(false, true, false, false, false, true, true, false),
                new Requirements(8192, 87040, "i5", "GTX", "Windows 10", "Minimum: ...", "Recommended: ..."));
    }

    private static CatalogEntry withGenres(CatalogEntry e, List<String> genres) {
        return new CatalogEntry(e.externalId(), e.name(), e.kind(), e.free(), e.earlyAccess(), e.releaseDate(),
                e.shortDescription(), e.description(), e.coverUrl(), e.metacriticScore(), genres, e.modes(), e.requirements());
    }

    private static CatalogEntry withRequirements(CatalogEntry e, Requirements r) {
        return new CatalogEntry(e.externalId(), e.name(), e.kind(), e.free(), e.earlyAccess(), e.releaseDate(),
                e.shortDescription(), e.description(), e.coverUrl(), e.metacriticScore(), e.genres(), e.modes(), r);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    @Test
    void storesTheWholeFicha() {
        long id = game("nombre de la biblioteca");

        service.apply(id, Optional.of(entry()));

        var row = jdbc.queryForMap("SELECT * FROM game WHERE id = ?", id);
        assertThat(row.get("name")).isEqualTo("Counter-Strike 2");
        assertThat(row.get("kind")).isEqualTo("GAME");
        assertThat(row.get("is_free")).isEqualTo(true);
        assertThat(row.get("early_access")).isEqualTo(false);
        assertThat(row.get("release_date").toString()).isEqualTo("2012-08-21");
        assertThat(row.get("short_description")).isEqualTo("Corta");
        assertThat(row.get("description")).isEqualTo("Descripcion larga");
        assertThat(row.get("cover_url")).isEqualTo("https://cdn/cover.jpg");
        assertThat(((Number) row.get("metacritic_score")).intValue()).isEqualTo(83);
        assertThat(row.get("enrichment_status")).isEqualTo("ENRICHED");
        assertThat(row.get("enriched_at")).isNotNull();
    }

    @Test
    void storesGenresModesAndRequirements() {
        long id = game("g");

        service.apply(id, Optional.of(entry()));

        assertThat(jdbc.queryForList("SELECT ge.name FROM game_genre gg JOIN genre ge ON ge.id = gg.genre_id WHERE gg.game_id = ? ORDER BY 1",
                String.class, id)).containsExactly("Action", "Indie");
        var mode = jdbc.queryForMap("SELECT * FROM game_mode WHERE game_id = ?", id);
        assertThat(mode).containsEntry("multiplayer", true).containsEntry("pvp", true).containsEntry("pvp_online", true)
                .containsEntry("singleplayer", false).containsEntry("coop", false);
        assertThat(mode.get("max_players")).isNull();
        var req = jdbc.queryForMap("SELECT * FROM game_requirements WHERE game_id = ?", id);
        assertThat(req).containsEntry("min_ram_mb", 8192).containsEntry("min_storage_mb", 87040)
                .containsEntry("min_cpu_text", "i5").containsEntry("raw_minimum", "Minimum: ...");
    }

    @Test
    void theHardwareLevelsAreComputedWhenTheFichaArrives() {
        long id = game("g");

        service.apply(id, Optional.of(withRequirements(entry(),
                new Requirements(8192, 1024, "Intel Core i5-4460", "NVIDIA GeForce GTX 960", "Windows 10", "Minimum", null))));

        var req = jdbc.queryForMap("SELECT * FROM game_requirements WHERE game_id = ?", id);
        assertThat(req).containsEntry("min_gpu_tier", 6).containsEntry("min_gpu_name", "GTX 960").containsEntry("min_cpu_tier", 4);
        assertThat(req.get("tiers_version")).isEqualTo(com.gonza.quejugamos.hardware.GpuMatcher.standard().version());
    }

    @Test
    void applyingTheSameFichaTwiceChangesNothing() {
        long id = game("g");
        service.apply(id, Optional.of(entry()));
        service.apply(id, Optional.of(entry()));

        assertThat(count("SELECT count(*) FROM game_genre")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM genre")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM game_mode")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM game_requirements")).isEqualTo(1);
    }

    @Test
    void aSecondApplyReplacesGenresInsteadOfAccumulatingThem() {
        long id = game("g");
        service.apply(id, Optional.of(entry()));

        service.apply(id, Optional.of(withGenres(entry(), List.of("RPG"))));

        assertThat(jdbc.queryForList("SELECT ge.name FROM game_genre gg JOIN genre ge ON ge.id = gg.genre_id WHERE gg.game_id = ?",
                String.class, id)).containsExactly("RPG");
    }

    @Test
    void gamesShareGenreRows() {
        long a = game("a");
        long b = game("b");

        service.apply(a, Optional.of(withGenres(entry(), List.of("Action"))));
        service.apply(b, Optional.of(withGenres(entry(), List.of("Action", "RPG"))));

        assertThat(count("SELECT count(*) FROM genre")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM game_genre")).isEqualTo(3);
    }

    @Test
    void modesAreUpdatedOnReapply() {
        long id = game("g");
        service.apply(id, Optional.of(entry()));
        CatalogEntry changed = new CatalogEntry("730", "X", "GAME", false, false, null, null, null, null, null, List.of(),
                new GameModes(true, true, true, true, false, false, false, false), null);

        service.apply(id, Optional.of(changed));

        assertThat(jdbc.queryForMap("SELECT * FROM game_mode WHERE game_id = ?", id))
                .containsEntry("singleplayer", true).containsEntry("coop_online", true).containsEntry("pvp", false);
    }

    @Test
    void requirementsThatDisappearFromTheFichaAreRemoved() {
        long id = game("g");
        service.apply(id, Optional.of(entry()));

        service.apply(id, Optional.of(withRequirements(entry(), null)));

        assertThat(count("SELECT count(*) FROM game_requirements")).isZero();
    }

    @Test
    void anUnavailableGameIsMarkedAndKeepsWhatWeKnew() {
        long id = game("Nombre original");

        service.apply(id, Optional.empty());

        assertThat(jdbc.queryForObject("SELECT enrichment_status FROM game", String.class)).isEqualTo("UNAVAILABLE");
        assertThat(jdbc.queryForObject("SELECT enriched_at IS NOT NULL FROM game", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject("SELECT name FROM game", String.class)).isEqualTo("Nombre original");
        assertThat(count("SELECT count(*) FROM game_mode")).isZero();
    }

    @Test
    void aGameThatWasUnavailableCanBecomeEnrichedLater() {
        long id = game("g");
        service.apply(id, Optional.empty());

        service.apply(id, Optional.of(entry()));

        assertThat(jdbc.queryForObject("SELECT enrichment_status FROM game", String.class)).isEqualTo("ENRICHED");
    }

    @Test
    void anUnavailableAnswerDoesNotErasePreviousEnrichment() {
        long id = game("g");
        service.apply(id, Optional.of(entry()));

        service.apply(id, Optional.empty());

        assertThat(count("SELECT count(*) FROM game_genre")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT description FROM game", String.class)).isEqualTo("Descripcion larga");
    }

    @Test
    void blankTextsAreStoredAsNullAndAMissingNameKeepsTheCurrentOne() {
        long id = game("Nombre actual");
        CatalogEntry e = new CatalogEntry("1", null, "GAME", false, false, null, "  ", "", "", null, List.of(),
                new GameModes(false, false, false, false, false, false, false, false), null);

        service.apply(id, Optional.of(e));

        var row = jdbc.queryForMap("SELECT * FROM game WHERE id = ?", id);
        assertThat(row.get("name")).isEqualTo("Nombre actual");
        assertThat(row.get("short_description")).isNull();
        assertThat(row.get("description")).isNull();
        assertThat(row.get("cover_url")).isNull();
    }

    @Test
    void aVeryLongNameIsTruncated() {
        long id = game("g");
        CatalogEntry e = new CatalogEntry("1", "n".repeat(500), "GAME", false, false, null, null, null, null, null, List.of(),
                new GameModes(false, false, false, false, false, false, false, false), null);

        service.apply(id, Optional.of(e));

        assertThat(jdbc.queryForObject("SELECT length(name) FROM game", Integer.class)).isEqualTo(300);
    }

    @Test
    void anUnknownGameFails() {
        assertThatThrownBy(() -> service.apply(99999, Optional.of(entry()))).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.apply(99999, Optional.empty())).isInstanceOf(NotFoundException.class);
    }

    @Test
    void aFailureMidwayLeavesNothingPartiallySaved() {
        long id = game("g");
        // El puntaje de Metacritic fuera de rango lo rechaza la base al actualizar el juego.
        CatalogEntry bad = new CatalogEntry("1", "X", "GAME", false, false, null, null, null, null, 150, List.of("Action"),
                new GameModes(false, true, false, false, false, false, false, false), null);

        assertThatThrownBy(() -> service.apply(id, Optional.of(bad))).isInstanceOf(RuntimeException.class);

        assertThat(jdbc.queryForObject("SELECT enrichment_status FROM game", String.class)).isEqualTo("PENDING");
        assertThat(count("SELECT count(*) FROM game_genre")).isZero();
        assertThat(count("SELECT count(*) FROM game_mode")).isZero();
    }
}
