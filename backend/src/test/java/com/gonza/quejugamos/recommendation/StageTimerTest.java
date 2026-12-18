package com.gonza.quejugamos.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Iterator;
import java.util.List;
import org.junit.jupiter.api.Test;

class StageTimerTest {

    private static StageTimer timerAt(Long... millis) {
        Iterator<Long> it = List.of(millis).iterator();
        return new StageTimer(() -> it.next() * 1_000_000);
    }

    @Test
    void eachStageIsTheTimeSinceThePreviousOne() {
        StageTimer t = timerAt(100L, 103L, 115L, 150L);
        t.lap("jugadores");
        t.lap("candidatos");
        t.lap("motor");

        assertThat(t.millis()).containsExactly(
                java.util.Map.entry("jugadores", 3L), java.util.Map.entry("candidatos", 12L), java.util.Map.entry("motor", 35L));
        assertThat(t.totalMillis()).isEqualTo(50);
        assertThat(t).hasToString("jugadores 3 ms, candidatos 12 ms, motor 35 ms, total 50 ms");
    }

    @Test
    void aRepeatedStageAddsUp() {
        StageTimer t = timerAt(0L, 5L, 7L, 10L);
        t.lap("base");
        t.lap("motor");
        t.lap("base");

        assertThat(t.millis()).containsEntry("base", 8L).containsEntry("motor", 2L);
    }
}
