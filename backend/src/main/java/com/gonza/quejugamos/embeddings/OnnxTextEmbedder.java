package com.gonza.quejugamos.embeddings;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.nio.LongBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Calcula embeddings en el propio servidor con un modelo ONNX (D-29): sin API externa, sin costo por uso y sin que
 * el catalogo salga de la maquina. El modelo y su {@code tokenizer.json} se bajan aparte (scripts/descargar-modelo.sh).
 */
public final class OnnxTextEmbedder implements TextEmbedder {

    /** Como se resume la salida del modelo (un vector por token) en un solo vector por texto. */
    public enum Pooling {
        /** El vector del token [CLS] (bge). */
        CLS,
        /** El promedio de los vectores de todos los tokens (MiniLM). */
        MEAN
    }

    private static final int BATCH = 16;

    private final String name;
    private final Pooling pooling;
    private final int maxTokens;
    private final WordPieceTokenizer tokenizer;
    private final OrtEnvironment env = OrtEnvironment.getEnvironment();
    private final OrtSession session;
    private final Set<String> inputs;

    public OnnxTextEmbedder(String name, Path modelDir, Pooling pooling, int maxTokens) {
        this.name = name;
        this.pooling = pooling;
        this.maxTokens = maxTokens;
        this.tokenizer = WordPieceTokenizer.fromTokenizerJson(modelDir.resolve("tokenizer.json"));
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            this.session = env.createSession(modelDir.resolve("model.onnx").toString(), options);
            this.inputs = session.getInputNames();
        } catch (OrtException e) {
            throw new IllegalStateException("No se pudo cargar el modelo de " + modelDir, e);
        }
    }

    @Override
    public String modelName() {
        return name;
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        List<float[]> out = new ArrayList<>(texts.size());
        for (int from = 0; from < texts.size(); from += BATCH) {
            out.addAll(embedBatch(texts.subList(from, Math.min(texts.size(), from + BATCH))));
        }
        return out;
    }

    private List<float[]> embedBatch(List<String> texts) {
        List<long[]> ids = texts.stream().map(t -> tokenizer.encode(t, maxTokens)).toList();
        int length = ids.stream().mapToInt(a -> a.length).max().orElse(0);
        int n = ids.size();
        long[] inputIds = new long[n * length];
        long[] mask = new long[n * length];
        for (int i = 0; i < n; i++) {
            System.arraycopy(ids.get(i), 0, inputIds, i * length, ids.get(i).length);
            for (int j = 0; j < ids.get(i).length; j++) {
                mask[i * length + j] = 1;
            }
        }
        long[] shape = {n, length};
        Map<String, OnnxTensor> feed = new java.util.HashMap<>();
        try {
            feed.put("input_ids", OnnxTensor.createTensor(env, LongBuffer.wrap(inputIds), shape));
            feed.put("attention_mask", OnnxTensor.createTensor(env, LongBuffer.wrap(mask), shape));
            if (inputs.contains("token_type_ids")) {
                feed.put("token_type_ids", OnnxTensor.createTensor(env, LongBuffer.wrap(new long[n * length]), shape));
            }
            try (OrtSession.Result result = session.run(feed)) {
                float[][][] hidden = (float[][][]) result.get(0).getValue();
                List<float[]> vectors = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    vectors.add(pool(hidden[i], ids.get(i).length));
                }
                return vectors;
            }
        } catch (OrtException e) {
            throw new IllegalStateException("Fallo el calculo de embeddings", e);
        } finally {
            feed.values().forEach(OnnxTensor::close);
        }
    }

    private float[] pool(float[][] tokens, int realLength) {
        int dim = tokens[0].length;
        float[] v = new float[dim];
        if (pooling == Pooling.CLS) {
            System.arraycopy(tokens[0], 0, v, 0, dim);
        } else {
            for (int t = 0; t < realLength; t++) {
                for (int d = 0; d < dim; d++) {
                    v[d] += tokens[t][d];
                }
            }
            for (int d = 0; d < dim; d++) {
                v[d] /= realLength;
            }
        }
        return normalize(v);
    }

    static float[] normalize(float[] v) {
        double sum = 0;
        for (float x : v) {
            sum += x * x;
        }
        double norm = Math.sqrt(sum);
        if (norm == 0) {
            return v;
        }
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = (float) (v[i] / norm);
        }
        return out;
    }

    @Override
    public void close() {
        try {
            session.close();
        } catch (OrtException e) {
            throw new IllegalStateException(e);
        }
    }
}
