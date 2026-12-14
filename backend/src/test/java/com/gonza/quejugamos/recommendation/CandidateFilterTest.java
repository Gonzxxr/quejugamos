package com.gonza.quejugamos.recommendation;

import static com.gonza.quejugamos.recommendation.Fixtures.COOP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.COUCH_COOP;
import static com.gonza.quejugamos.recommendation.Fixtures.MULTI;
import static com.gonza.quejugamos.recommendation.Fixtures.PVP_ONLINE;
import static com.gonza.quejugamos.recommendation.Fixtures.SINGLE;
import static com.gonza.quejugamos.recommendation.Fixtures.tags;
import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.catalog.GameModes;
import org.junit.jupiter.api.Test;

class CandidateFilterTest {

    private static Candidate game(String name, GameModes modes, String... genres) {
        return Fixtures.game(1, name, modes, tags("X"), genres);
    }

    @Test
    void aNormalGameIsPlayableSolo() {
        assertThat(CandidateFilter.isPlayable(game("Vampire Survivors", COOP_ONLINE, "Action", "RPG"), false)).isTrue();
    }

    @Test
    void soloAcceptsOnlineOnlyGamesBecauseYouCanQueueAlone() {
        assertThat(CandidateFilter.isPlayable(game("Counter-Strike 2", MULTI, "Action"), false)).isTrue();
    }

    @Test
    void vrOnlyGamesAreExcludedBecauseMostPeopleHaveNoHeadset() {
        GameModes vrOnly = new GameModes(true, false, false, false, false, false, false, false, true);

        assertThat(CandidateFilter.isPlayable(game("Propagation VR", vrOnly, "Action"), false)).isFalse();
    }

    @Test
    void softwareThatSteamCallsAGameIsExcluded() {
        assertThat(CandidateFilter.isPlayable(game("Wallpaper Engine", SINGLE, "Animation & Modeling", "Casual"), false)).isFalse();
    }

    @Test
    void playtestsAreExcludedButSimilarWordsAreNot() {
        assertThat(CandidateFilter.isPlayable(game("Permafrost Playtest", SINGLE, "Survival"), false)).isFalse();
        assertThat(CandidateFilter.isPlayable(game("PLAYTEST Arena", SINGLE, "Action"), false)).isFalse();
        assertThat(CandidateFilter.isPlayable(game("Playtesters Revenge", SINGLE, "Action"), false)).isTrue();
    }

    @Test
    void aGameWithoutGenresIsExcluded() {
        assertThat(CandidateFilter.isPlayable(game("Misterio", SINGLE), false)).isFalse();
    }

    @Test
    void aGroupNeedsOnlineMultiplayer() {
        assertThat(CandidateFilter.isPlayable(game("Ancestors", SINGLE, "Adventure"), true)).isFalse();
        assertThat(CandidateFilter.isPlayable(game("Strange Brigade", COOP_ONLINE, "Action"), true)).isTrue();
        assertThat(CandidateFilter.isPlayable(game("PUBG", PVP_ONLINE, "Action"), true)).isTrue();
        assertThat(CandidateFilter.isPlayable(game("Counter-Strike 2", MULTI, "Action"), true)).isTrue();
        assertThat(CandidateFilter.isPlayable(game("Sillon", COUCH_COOP, "Party"), true)).isFalse();
        assertThat(CandidateFilter.isPlayable(game("Sillon", COUCH_COOP, "Party"), false)).isTrue();
    }

    @Test
    void aGameThatIsBothLocalAndOnlineIsFineForAGroup() {
        GameModes both = new GameModes(true, true, true, true, true, false, false, false);

        assertThat(CandidateFilter.isPlayable(game("Ambos", both, "Action"), true)).isTrue();
    }
}
