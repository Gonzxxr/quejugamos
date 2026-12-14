package com.gonza.quejugamos.hardware;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CpuRatingTest {

    /** Textos reales de requisitos minimos (14 dic 2026). -1 = no se reconoce. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Intel(R) Core(TM) i5-4460 or AMD equivalent           | 4
            Intel Celeron 1800 MHz                                | 1
            Core i3                                               | 2
            i5 6600K                                              | 5
            Intel Core i3-6100 / AMD Ryzen 3 1200 or better       | 4
            INTEL CORE I5-8400 or AMD RYZEN 3 3300X               | 5
            Intel Core 2 Duo 1,66 GHz                             | 1
            Intel® Core™ i5-6300HQ                                | 5
            2.0 GHz Dual Core Processor                           | 1
            2.5 GHz                                               | 1
            Quad core CPU                                         | 2
            AMD FX-8350 or Intel Core i5-3570                     | 3
            AMD Ryzen 5 1600 / Intel Core i5-7600K                | 5
            Intel Core i7-4770K or AMD Ryzen 5 1500X              | 5
            Intel Core i5-8250U                                   | 5
            AMD Phenom II X4 965                                  | 2
            Recent processor                                      | -1
            Core i3-380UM 1.33GHz                                 | 1
            """)
    void readsRealStoreRequirements(String text, int tier) {
        assertThat(CpuRating.requirement(text).orElse(-1)).as(text).isEqualTo(tier);
    }

    /** Lo que informa la PC (os.cpus()[0].model). */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            12th Gen Intel(R) Core(TM) i5-12400F                  | 9
            AMD Ryzen 7 5800X 8-Core Processor                    | 9
            Intel(R) Core(TM) i7-8750H CPU @ 2.20GHz              | 7
            AMD Ryzen 5 3600 6-Core Processor                     | 6
            Intel(R) Core(TM) Ultra 7 155H                        | 10
            AMD Ryzen 7 7840HS w/ Radeon 780M Graphics            | 10
            """)
    void readsWhatThePcReports(String detected, int tier) {
        assertThat(CpuRating.ofDetected(detected).orElse(-1)).as(detected).isEqualTo(tier);
    }

    @Test
    void theLevelAlwaysStaysInsideTheScale() {
        // Caso real que rompio el recalculo: 1.a generacion + i3 + bajo consumo daba 0.
        for (String cpu : new String[] {"Core i3-380UM", "Core i3-330UM", "Ryzen 3 2200U", "Core i9-14900KS", "Core Ultra 9 285K"}) {
            assertThat(CpuRating.ofDetected(cpu).orElseThrow()).as(cpu).isBetween(1, 12);
            assertThat(CpuRating.requirement(cpu).orElseThrow()).as(cpu).isBetween(1, 12);
        }
    }

    @Test
    void aNewerCpuOfTheSameRangeIsHigher() {
        assertThat(CpuRating.ofDetected("Core i5-12400").orElseThrow()).isGreaterThan(CpuRating.ofDetected("Core i5-4460").orElseThrow());
        assertThat(CpuRating.ofDetected("Ryzen 5 5600").orElseThrow()).isGreaterThan(CpuRating.ofDetected("Ryzen 5 1600").orElseThrow());
    }
}
