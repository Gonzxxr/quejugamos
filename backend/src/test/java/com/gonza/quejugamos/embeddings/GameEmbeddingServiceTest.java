package com.gonza.quejugamos.embeddings;

import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.recommendation.GameEmbeddings;
import com.gonza.quejugamos.recommendation.RecommendationData;
import com.gonza.quejugamos.support.CatalogSeeder;
import com.gonza.quejugamos.support.IntegrationTestBase;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class GameEmbeddingServiceTest extends IntegrationTestBase {

    /** Modelo falso: un vector de 2 numeros segun si el texto habla de granjas, con norma 1. Cuenta cuantos textos recibio. */
    static final class FakeEmbedder implements TextEmbedder {
        int texts;

        @Override
        public String modelName() {
            return "fake";
        }

        @Override
        public List<float[]> embed(List<String> input) {
            texts += input.size();
            return input.stream().map(t -> t.toLowerCase().contains("farm") ? new float[] {0, 1} : new float[] {1, 0}).toList();
        }

        @Override
        public void close() {
        }
    }

    @Autowired
    RecommendationData data;

    CatalogSeeder seed;
    FakeEmbedder model;
    GameEmbeddingService service;

    @BeforeEach
    void setUp() {
        seed = new CatalogSeeder(jdbc);
        model = new FakeEmbedder();
        service = new GameEmbeddingService(jdbc, new EmbeddingProperties("fake", OnnxTextEmbedder.Pooling.CLS, null, 256, 500), model);
    }

    private GameEmbeddings stored() {
        // RecommendationData guarda los vectores unos minutos; se arma uno nuevo con el mismo modelo para leer en limpio.
        return new RecommendationData(jdbc.getDataSource() == null ? null
                : org.springframework.jdbc.core.simple.JdbcClient.create(jdbc), "fake",
                java.time.Clock.systemUTC(), java.time.Duration.ZERO).loadEmbeddings();
    }

    @Test
    void calculatesAVectorForEveryGameWithAFile() {
        long a = seed.game("Stardew Farm", false, "single", "Simulation");
        long b = seed.game("Arena Shooter", false, "coop", "Action");

        assertThat(service.refresh(100)).isEqualTo(2);

        GameEmbeddings vectors = stored();
        assertThat(vectors.get(a)).containsExactly(0f, 1f);
        assertThat(vectors.get(b)).containsExactly(1f, 0f);
    }

    @Test
    void doesNothingWhenNothingChanged() {
        seed.game("Arena Shooter", false, "coop", "Action");
        service.refresh(100);
        int before = model.texts;

        assertThat(service.refresh(100)).isZero();
        assertThat(model.texts).isEqualTo(before);
    }

    @Test
    void recalculatesOnlyTheGameWhoseTagsChanged() {
        long changed = seed.game("Arena Shooter", false, "coop", "Action");
        seed.game("Other Shooter", false, "coop", "Action");
        service.refresh(100);

        seed.tags(changed, "Farming Sim");

        assertThat(service.refresh(100)).isEqualTo(1);
        assertThat(stored().get(changed)).containsExactly(0f, 1f);
    }

    @Test
    void respectsThePerRunLimit() {
        seed.game("Uno", false, "coop", "Action");
        seed.game("Dos", false, "coop", "Action");
        seed.game("Tres", false, "coop", "Action");

        assertThat(service.refresh(2)).isEqualTo(2);
        assertThat(service.refresh(2)).isEqualTo(1);
        assertThat(service.refresh(2)).isZero();
    }

    @Test
    void aVectorFromAnotherModelIsNotUsedAndGetsReplaced() {
        long g = seed.game("Arena Shooter", false, "coop", "Action");
        service.refresh(100);
        jdbc.update("UPDATE game_embedding SET model = 'viejo'");

        assertThat(stored().vectors()).isEmpty();
        assertThat(service.refresh(100)).isEqualTo(1);
        assertThat(stored().get(g)).isNotNull();
    }

    @Test
    void textLeadsWithNameGenresAndTagsAndCutsTheLongDescription() {
        String text = GameText.of("Brotato", List.of("Action", "Indie"), List.of("Roguelike", "Bullet Hell"), "Short.", null);
        assertThat(text).isEqualTo("Brotato. Genres: Action, Indie. Tags: Roguelike, Bullet Hell. Short.");

        String longText = GameText.of("X", List.of(), List.of(), null, "a ".repeat(2000));
        assertThat(longText.length()).isLessThanOrEqualTo(2 + GameText.MAX_DESCRIPTION_CHARS + 2);
    }

    @Test
    void theHashChangesWithTheModelAndWithTheText() {
        assertThat(GameText.hash("a", "texto")).isNotEqualTo(GameText.hash("b", "texto"));
        assertThat(GameText.hash("a", "texto")).isNotEqualTo(GameText.hash("a", "otro"));
        assertThat(GameText.hash("a", "texto")).isEqualTo(GameText.hash("a", "texto")).hasSize(64);
    }
}
