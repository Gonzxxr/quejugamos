package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.Fixtures.COOP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.COUCH_COOP;
import static com.gonza.quejugamos.recommendation.Fixtures.MULTI;
import static com.gonza.quejugamos.recommendation.Fixtures.PVP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.SINGLE;
import static com.gonza.quejugamos.recommendation.Fixtures.game;
import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.catalog.GameModes;
import org.junit.jupiter.api.Test;

class CandidateFilterTest {

    @Test
    void aNormalGameIsPlayableSolo() {
        assertThat(CandidateFilter.isPlayable(game(1, "Vampire Survivors", COOP_ONLINE, "Action", "RPG"), false)).isTrue();
    }

    @Test
    void soloAcceptsOnlineOnlyGamesBecauseYouCanQueueAlone() {
        assertThat(CandidateFilter.isPlayable(game(1, "Counter-Strike 2", MULTI, "Action"), false)).isTrue();
    }

    @Test
    void softwareThatSteamCallsAGameIsExcluded() {
        // Caso real: Wallpaper Engine.
        Candidate wallpaper = game(1, "Wallpaper Engine", SINGLE, "Animation & Modeling", "Casual", "Design & Illustration");

        assertThat(CandidateFilter.isPlayable(wallpaper, false)).isFalse();
    }

    @Test
    void playtestsAreExcluded() {
        assertThat(CandidateFilter.isPlayable(game(1, "Permafrost Playtest", SINGLE, "Survival"), false)).isFalse();
        assertThat(CandidateFilter.isPlayable(game(2, "PLAYTEST Arena", SINGLE, "Action"), false)).isFalse();
    }

    @Test
    void aWordThatMerelyContainsPlaytestIsNotExcluded() {
        assertThat(CandidateFilter.isPlayable(game(1, "Playtesters Revenge", SINGLE, "Action"), false)).isTrue();
    }

    @Test
    void aGameWithoutGenresIsExcludedBecauseWeKnowNothingAboutIt() {
        assertThat(CandidateFilter.isPlayable(game(1, "Misterio", SINGLE), false)).isFalse();
    }

    @Test
    void aGroupNeedsMultiplayer() {
        assertThat(CandidateFilter.isPlayable(game(1, "Ancestors", SINGLE, "Adventure"), true)).isFalse();
        assertThat(CandidateFilter.isPlayable(game(2, "Strange Brigade", COOP_ONLINE, "Action"), true)).isTrue();
        assertThat(CandidateFilter.isPlayable(game(3, "PUBG", PVP_ONLINE, "Action"), true)).isTrue();
    }

    @Test
    void plainMultiplayerLikeCounterStrikeCountsForAGroup() {
        assertThat(CandidateFilter.isPlayable(game(1, "Counter-Strike 2", MULTI, "Action"), true)).isTrue();
    }

    @Test
    void aCouchOnlyGameIsNotForAGroupPlayingFromHome() {
        assertThat(CandidateFilter.isPlayable(game(1, "Sillon", COUCH_COOP, "Party"), true)).isFalse();
        assertThat(CandidateFilter.isPlayable(game(1, "Sillon", COUCH_COOP, "Party"), false)).isTrue();
    }

    @Test
    void aGameThatIsBothLocalAndOnlineIsFineForAGroup() {
        GameModes both = new GameModes(true, true, true, true, true, false, false, false);

        assertThat(CandidateFilter.isPlayable(game(1, "Ambos", both, "Action"), true)).isTrue();
    }
}
