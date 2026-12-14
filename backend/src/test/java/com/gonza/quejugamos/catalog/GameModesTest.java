package com.gonza.quejugamos.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class GameModesTest {

    @Test
    void singlePlayerOnly() {
        GameModes m = GameModes.fromCategories(List.of("Single-player", "Steam Achievements"));

        assertThat(m.singleplayer()).isTrue();
        assertThat(m.multiplayer()).isFalse();
        assertThat(m.coop()).isFalse();
        assertThat(m.pvp()).isFalse();
    }

    @Test
    void multiplayerWithoutPvpOrCoopIsStillMultiplayer() {
        // Es el caso real de Counter-Strike 2 en la tienda de Steam.
        GameModes m = GameModes.fromCategories(List.of("Multi-player", "Cross-Platform Multiplayer", "Steam Workshop"));

        assertThat(m.multiplayer()).isTrue();
        assertThat(m.pvp()).isFalse();
        assertThat(m.coop()).isFalse();
        assertThat(m.singleplayer()).isFalse();
    }

    @Test
    void onlineCoopImpliesCoopAndMultiplayer() {
        GameModes m = GameModes.fromCategories(List.of("Single-player", "Co-op", "Online Co-op"));

        assertThat(m.coop()).isTrue();
        assertThat(m.coopOnline()).isTrue();
        assertThat(m.coopLocal()).isFalse();
        assertThat(m.multiplayer()).isTrue();
        assertThat(m.singleplayer()).isTrue();
    }

    @Test
    void anUnqualifiedCoopIsNotAssumedOnline() {
        GameModes m = GameModes.fromCategories(List.of("Co-op"));

        assertThat(m.coop()).isTrue();
        assertThat(m.coopOnline()).isFalse();
        assertThat(m.coopLocal()).isFalse();
    }

    @Test
    void splitScreenAndLanAreLocal() {
        assertThat(GameModes.fromCategories(List.of("Shared/Split Screen Co-op")).coopLocal()).isTrue();
        assertThat(GameModes.fromCategories(List.of("LAN Co-op")).coopLocal()).isTrue();
        assertThat(GameModes.fromCategories(List.of("Shared/Split Screen PvP")).pvpLocal()).isTrue();
        assertThat(GameModes.fromCategories(List.of("LAN PvP")).pvpLocal()).isTrue();
    }

    @Test
    void onlinePvpImpliesPvpAndMultiplayer() {
        GameModes m = GameModes.fromCategories(List.of("PvP", "Online PvP"));

        assertThat(m.pvp()).isTrue();
        assertThat(m.pvpOnline()).isTrue();
        assertThat(m.pvpLocal()).isFalse();
        assertThat(m.multiplayer()).isTrue();
    }

    @Test
    void mmoIsMultiplayer() {
        assertThat(GameModes.fromCategories(List.of("MMO")).multiplayer()).isTrue();
    }

    @Test
    void matchingIgnoresCaseAndSurroundingSpaces() {
        assertThat(GameModes.fromCategories(List.of("  ONLINE co-op ")).coopOnline()).isTrue();
    }

    @Test
    void noCategoriesMeansNoModes() {
        GameModes m = GameModes.fromCategories(List.of());

        assertThat(m).isEqualTo(new GameModes(false, false, false, false, false, false, false, false));
    }

    @Test
    void unrelatedCategoriesAreIgnored() {
        GameModes m = GameModes.fromCategories(List.of("Steam Trading Cards", "Stereo Sound", "Remote Play on TV"));

        assertThat(m.multiplayer()).isFalse();
        assertThat(m.singleplayer()).isFalse();
    }

    @Test
    void vrOnlyComesFromItsOwnCategoryNotFromVrSupport() {
        org.assertj.core.api.Assertions.assertThat(GameModes.fromCategories(java.util.List.of("Single-player", "VR Only")).vrOnly()).isTrue();
        org.assertj.core.api.Assertions.assertThat(GameModes.fromCategories(java.util.List.of("Single-player", "VR Supported")).vrOnly()).isFalse();
    }
}
