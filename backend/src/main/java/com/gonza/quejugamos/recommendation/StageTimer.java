package com.gonza.quejugamos.recommendation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Cuanto tardo cada etapa de una recomendacion, para el log. Medido el 18 dic 2026: sin esto no se sabia si el
 * tiempo se iba en la base o en el motor.
 */
final class StageTimer {

    private final LongSupplier nanos;
    private final long start;
    private final Map<String, Long> stages = new LinkedHashMap<>();
    private long last;

    StageTimer() {
        this(System::nanoTime);
    }

    StageTimer(LongSupplier nanos) {
        this.nanos = nanos;
        this.start = nanos.getAsLong();
        this.last = start;
    }

    /** Cierra la etapa que venia corriendo, con este nombre. */
    void lap(String stage) {
        long now = nanos.getAsLong();
        stages.merge(stage, now - last, Long::sum);
        last = now;
    }

    long totalMillis() {
        return (last - start) / 1_000_000;
    }

    Map<String, Long> nanos() {
        return Collections.unmodifiableMap(stages);
    }

    Map<String, Long> millis() {
        Map<String, Long> out = new LinkedHashMap<>();
        stages.forEach((k, v) -> out.put(k, v / 1_000_000));
        return out;
    }

    /** Por ejemplo: "jugadores 3 ms, candidatos 12 ms, total 15 ms". */
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        millis().forEach((k, v) -> sb.append(k).append(' ').append(v).append(" ms, "));
        return sb.append("total ").append(totalMillis()).append(" ms").toString();
    }
}
