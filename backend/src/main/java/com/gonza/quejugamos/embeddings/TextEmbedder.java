package com.gonza.quejugamos.embeddings;

import java.util.List;

/** Convierte texto en un vector que representa su significado: textos parecidos dan vectores parecidos. */
public interface TextEmbedder extends AutoCloseable {

    /** Nombre del modelo; se guarda junto al vector para saber con que se calculo (los de modelos distintos no se comparan). */
    String modelName();

    /** Un vector de largo 1 (norma 1) por texto, en el mismo orden: el producto punto es el coseno. */
    List<float[]> embed(List<String> texts);

    @Override
    void close();
}
