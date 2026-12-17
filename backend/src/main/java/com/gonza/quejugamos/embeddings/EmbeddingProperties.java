package com.gonza.quejugamos.embeddings;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * El modelo local de embeddings (D-29).
 *
 * @param modelDir  donde estan los modelos; por defecto {@code ~/.local/share/quejugamos/models}
 * @param model     carpeta del modelo dentro de {@code modelDir}; tambien es el nombre que se guarda con cada vector
 * @param pooling   {@code CLS} para bge, {@code MEAN} para MiniLM
 * @param maxTokens largo maximo del texto de un juego; lo que sobra se corta
 * @param perRun    cuantos juegos como maximo se calculan por pasada del worker
 */
@ConfigurationProperties(prefix = "quejugamos.embeddings")
public record EmbeddingProperties(
        @DefaultValue("bge-small-en-v1.5") String model,
        @DefaultValue("CLS") OnnxTextEmbedder.Pooling pooling,
        Path modelDir,
        @DefaultValue("256") int maxTokens,
        @DefaultValue("500") int perRun) {

    public EmbeddingProperties {
        if (modelDir == null) {
            modelDir = Path.of(System.getProperty("user.home"), ".local/share/quejugamos/models");
        }
    }
}
