package com.gonza.quejugamos.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class TagRarityTest {

    @Test
    void theRarerTheTagTheMoreItWeighs() {
        // Proporciones reales del catalogo (14 dic 2026): Action en el 51% de los juegos, Shooter en el 17%.
        TagRarity r = TagRarity.of(Map.of("Action", 1419, "Shooter", 490, "Roguelike", 150), 2803);

        assertThat(r.weight("Roguelike")).isGreaterThan(r.weight("Shooter"));
        assertThat(r.weight("Shooter")).isGreaterThan(r.weight("Action"));
        assertThat(r.weight("Action")).isGreaterThan(0);
    }

    @Test
    void anUnknownTagCountsAsRare() {
        TagRarity r = TagRarity.of(Map.of("Action", 1419), 2803);

        assertThat(r.weight("Nuevo")).isEqualTo(r.weight("Rarisimo que aparece una vez"));
        assertThat(r.weight("Nuevo")).isGreaterThan(r.weight("Action"));
    }

    @Test
    void withFewGamesFrequencyMeansNothingAndEveryTagWeighsTheSame() {
        TagRarity r = TagRarity.of(Map.of("Action", 3, "Roguelike", 1), 4);

        assertThat(r.weight("Action")).isEqualTo(1.0);
        assertThat(r.weight("Roguelike")).isEqualTo(1.0);
    }

    @Test
    void aTagInEveryGameStillCountsALittle() {
        assertThat(TagRarity.of(Map.of("Action", 1000), 1000).weight("Action")).isPositive();
    }

    @Test
    void aTagInMoreThanAFifthOfTheCatalogIsBroad() {
        TagRarity r = TagRarity.of(Map.of("Action", 450, "Strategy", 200, "Roguelike", 50), 1000);

        assertThat(r.broad("Action")).isTrue();
        assertThat(r.broad("Strategy")).isFalse();
        assertThat(r.broad("Roguelike")).isFalse();
        assertThat(r.broad("Desconocido")).isFalse();
        assertThat(TagRarity.of(Map.of("Action", 150), 199).broad("Action")).isFalse();
        assertThat(TagRarity.UNIFORM.broad("Action")).isFalse();
    }
}
