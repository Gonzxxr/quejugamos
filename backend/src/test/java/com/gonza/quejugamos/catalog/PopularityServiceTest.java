package com.gonza.quejugamos.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.identity.Provider;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class PopularityServiceTest extends IntegrationTestBase {

    @Autowired
    PopularityService service;

    @Test
    void aTopPageAddsNewGamesAsPendingAndRecordsPopularity() {
        int created = service.applyTopPage(Provider.STEAM, List.of(
                new PopularGame("570", "Dota 2", 200_000_000, 2_000_000, 500_000),
                new PopularGame("730", "Counter-Strike 2", 100_000_000, 8_000_000, 1_000_000)));

        assertThat(created).isEqualTo(2);
        var dota = jdbc.queryForMap("SELECT g.* FROM game g JOIN game_external_id e ON e.game_id = g.id WHERE e.external_id = '570'");
        assertThat(dota.get("name")).isEqualTo("Dota 2");
        assertThat(dota.get("owners_estimate")).isEqualTo(200_000_000L);
        assertThat(dota.get("enrichment_status")).isEqualTo("PENDING");
        assertThat(dota.get("tags_status")).isEqualTo("PENDING");
    }

    @Test
    void aGameAlreadyInTheCatalogIsUpdatedNotDuplicated() {
        service.applyTopPage(Provider.STEAM, List.of(new PopularGame("570", "Dota 2", 100, 10, 1)));

        int created = service.applyTopPage(Provider.STEAM, List.of(new PopularGame("570", "Dota 2", 200, 20, 2)));

        assertThat(created).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM game", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT owners_estimate FROM game", Long.class)).isEqualTo(200L);
    }

    @Test
    void tagsAreStoredWithVotesAndReplacedOnTheNextUpdate() {
        long id = jdbc.queryForObject("INSERT INTO game (name) VALUES ('VS') RETURNING id", Long.class);
        Map<String, Integer> tags = new LinkedHashMap<>();
        tags.put("Roguelike", 1224);
        tags.put("Bullet Hell", 1057);

        service.applyTags(id, Optional.of(new GameTags(tags, 250_000, 4_000, 5_000_000)));

        assertThat(jdbc.queryForList("SELECT t.name || ':' || gt.votes FROM game_tag gt JOIN tag t ON t.id = gt.tag_id ORDER BY gt.votes DESC",
                String.class)).containsExactly("Roguelike:1224", "Bullet Hell:1057");
        assertThat(jdbc.queryForObject("SELECT tags_status FROM game", String.class)).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT positive_reviews FROM game", Integer.class)).isEqualTo(250_000);

        service.applyTags(id, Optional.of(new GameTags(Map.of("Survivors", 10), 1, 1, 1)));
        assertThat(jdbc.queryForList("SELECT t.name FROM game_tag gt JOIN tag t ON t.id = gt.tag_id", String.class))
                .containsExactly("Survivors");
    }

    @Test
    void anUnknownGameAtTheSourceIsMarkedUnavailableAndKeepsWhatWeHad() {
        long id = jdbc.queryForObject("INSERT INTO game (name) VALUES ('X') RETURNING id", Long.class);
        service.applyTags(id, Optional.of(new GameTags(Map.of("Roguelike", 5), 1, 1, 1)));

        service.applyTags(id, Optional.empty());

        assertThat(jdbc.queryForObject("SELECT tags_status FROM game", String.class)).isEqualTo("UNAVAILABLE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM game_tag", Integer.class)).isEqualTo(1);
    }

    @Test
    void tagsForAGameThatDoesNotExistFail() {
        assertThatThrownBy(() -> service.applyTags(9999, Optional.empty())).isInstanceOf(NotFoundException.class);
    }
}
