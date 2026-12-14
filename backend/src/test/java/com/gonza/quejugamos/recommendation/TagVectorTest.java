package com.gonza.quejugamos.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TagVectorTest {

    @Test
    void tagsThatDescribeHowYouPlayOrTheBusinessAreNotTaste() {
        TagVector v = TagVector.fromVotes(Map.of(
                "Singleplayer", 2000, "Multiplayer", 1800, "Free to Play", 1500, "Roguelike", 1200, "VR", 900));

        assertThat(v.weights().keySet()).containsExactly("Roguelike");
        assertThat(v.weights().get("Roguelike")).isEqualTo(1.0);
    }

    @Test
    void droppingThoseTagsLeavesRoomForUpTo15RealOnes() {
        Map<String, Integer> votes = new LinkedHashMap<>();
        votes.put("Singleplayer", 5000);
        votes.put("Multiplayer", 4000);
        for (int i = 0; i < 16; i++) {
            votes.put("Tag " + i, 1000 - i);
        }

        assertThat(TagVector.fromVotes(votes).weights()).hasSize(15).containsKey("Tag 14").doesNotContainKey("Tag 15");
    }

    @Test
    void rarityTurnsDownCommonTags() {
        TagVector v = TagVector.fromVotes(Map.of("Action", 1000, "Roguelike", 1000));
        TagRarity rarity = TagRarity.of(Map.of("Action", 1500, "Roguelike", 100), 3000);

        TagVector weighted = v.weighted(rarity);

        assertThat(weighted.weights().get("Roguelike")).isGreaterThan(weighted.weights().get("Action") * 3);
    }
}
