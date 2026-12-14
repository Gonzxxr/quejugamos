package com.gonza.quejugamos.hardware;

import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.support.CatalogSeeder;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class RequirementTiersTest extends IntegrationTestBase {

    @Autowired
    RequirementTiers tiers;

    @Test
    void computesTheLevelsOfGamesWithoutThemOrWithAnOldTable() {
        CatalogSeeder seed = new CatalogSeeder(jdbc);
        long named = seed.game("Con modelo", false, "single", "Action");
        seed.requirements(named, "NVIDIA GeForce GTX 660 or AMD R9 270", "Intel Core i5-4460", 8192);
        long generic = seed.game("Generico", false, "single", "Action");
        seed.requirements(generic, "2GB VRAM", "2.5 GHz Dual Core", 4096);
        long old = seed.game("Tabla vieja", false, "single", "Action");
        seed.requirements(old, "GTX 1060", null, null);
        jdbc.update("UPDATE game_requirements SET tiers_version = 12345, min_gpu_tier = 1 WHERE game_id = ?", old);

        assertThat(tiers.refreshOutdated()).isEqualTo(3);
        assertThat(tiers.refreshOutdated()).isZero();

        Map<String, Object> a = jdbc.queryForMap("SELECT * FROM game_requirements WHERE game_id = ?", named);
        assertThat(a).containsEntry("min_gpu_tier", 5).containsEntry("min_gpu_name", "GTX 660")
                .containsEntry("min_gpu_estimated", false).containsEntry("min_cpu_tier", 4);
        Map<String, Object> b = jdbc.queryForMap("SELECT * FROM game_requirements WHERE game_id = ?", generic);
        assertThat(b).containsEntry("min_gpu_tier", 4).containsEntry("min_gpu_estimated", true).containsEntry("min_cpu_tier", 1);
        assertThat(jdbc.queryForObject("SELECT min_gpu_tier FROM game_requirements WHERE game_id = ?", Integer.class, old)).isEqualTo(8);
    }
}
