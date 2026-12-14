package com.gonza.quejugamos.hardware;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class GpuMatcherTest {

    private final GpuMatcher gpus = GpuMatcher.standard();

    private int req(String text) {
        return gpus.requirementTier(text).orElse(-1);
    }

    /** Textos reales de requisitos minimos de la tienda (14 dic 2026). -1 = no se reconoce. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            NVIDIA GeForce GTX 1060                                                        | 8
            Nvidia GT 710 or AMD Radeon HD 8570D                                           | 1
            NVIDIA GeForce GTX 660 or AMD R9 270 (2048 MB VRAM with Shader Model 5.0)      | 5
            HD Graphics 4000 or above                                                      | 2
            Intel HD 4400 or better                                                        | 2
            GTX 1060/970, R9 290 equivalent or better                                      | 7
            GeForce 8800 GT / AMD HD 6850 / Intel HD Graphics 4400 or above                | 2
            NVidia GTX 1050 / AMD RX550                                                    | 5
            Nvidia GTX 960 or AMD equivalent                                               | 6
            NVIDIA Geforce GTX660 TI                                                       | 6
            DirectX 11 graphics with 1 GB of memory (Intel UHD Graphics 620 or better)     | 2
            NVIDIA GeForce GTX 1660 6GB / AMD Radeon RX 5500 XT 8GB                        | 8
            NVIDIA GTX 1060 or AMD RX 5700                                                 | 8
            DirectX 9.0c Shader 3.0 supported, Nvidia 6800 or 7300 or better, ATI Radeon X1300 or better | 1
            NVIDIA GeForce GTX 970 / AMD Radeon RX 470 (4 GB VRAM)                         | 7
            Integrated                                                                     | 2
            Any Card                                                                       | 1
            2GB VRAM                                                                       | 4
            DirectX 10.1, Shader Model 4 GPU with 1024MB VRAM                              | 2
            DirectX 11 compatible GPU                                                      | 3
            256 MB                                                                         | 1
            DirectX 8.1 level Graphics Card (requires support for SSE)                     | 1
            1024x768 High Color +                                                          | -1
            NVIDIA® GeForce® GTX 1650 SUPER™                                               | 8
            NVIDIA GeForce RTX 2060 / AMD Radeon RX 5600 XT                                | 9
            Intel Arc A380                                                                 | 5
            """)
    void readsRealStoreRequirements(String text, int tier) {
        assertThat(req(text)).as(text).isEqualTo(tier);
    }

    @Test
    void withoutAModelTheLevelIsAnEstimateAndSaysSo() {
        assertThat(gpus.requirement("2 GB Graphic Card")).hasValueSatisfying(m -> {
            assertThat(m.vendor()).isEqualTo("?");
            assertThat(m.name()).isEqualTo("Placa con 2 GB");
        });
        assertThat(gpus.requirement("NVIDIA GeForce GTX 960")).hasValueSatisfying(m -> assertThat(m.vendor()).isEqualTo("NVIDIA"));
    }

    @Test
    void theLabelLooksLikeTheProductName() {
        assertThat(gpus.requirement("NVIDIA GTX 1060 6 GB or better")).hasValueSatisfying(m -> assertThat(m.label()).isEqualTo("GTX 1060 6 GB"));
        assertThat(gpus.requirement("Intel HD Graphics 4400")).hasValueSatisfying(m -> assertThat(m.label()).isEqualTo("HD Graphics 4400"));
        assertThat(gpus.requirement("GeForce GTX 1650 SUPER")).hasValueSatisfying(m -> assertThat(m.label()).isEqualTo("GTX 1650 Super"));
    }

    @Test
    void systemRamIsNotVideoMemory() {
        assertThat(gpus.requirement("4 GB RAM")).isEmpty();
    }

    @Test
    void longerNamesWinAndAreNotCountedTwice() {
        assertThat(gpus.findAll("GTX 1060 3GB")).extracting(GpuModel::tier).containsExactly(7);
        assertThat(gpus.findAll("RX 5700 XT")).extracting(GpuModel::tier).containsExactly(10);
        assertThat(gpus.findAll("GTX 1650 Super or GTX 1650")).extracting(GpuModel::tier).containsExactly(8, 7);
    }

    @Test
    void doesNotMatchInsideOtherWordsOrNumbers() {
        assertThat(gpus.findAll("2048 MB of RAM, 11060 MB storage")).isEmpty();
        assertThat(gpus.findAll("DirectX 11 with Shader Model 5")).isEmpty();
    }

    /** Lo que informa Electron en cada sistema (glRenderer / descripcion del adaptador). */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            NVIDIA GeForce RTX 3060/PCIe/SSE2                                                       | 10
            ANGLE (NVIDIA, NVIDIA GeForce RTX 3060 Direct3D11 vs_5_0 ps_5_0, D3D11)                 | 10
            AMD Radeon RX 6700 XT (radeonsi, navi22, LLVM 19.1.0, DRM 3.59)                         | 11
            Mesa Intel(R) UHD Graphics 620 (KBL GT2)                                                | 2
            NVIDIA GeForce RTX 4060 Laptop GPU/PCIe/SSE2                                            | 9
            ANGLE (Intel, Intel(R) Iris(R) Xe Graphics Direct3D11 vs_5_0 ps_5_0, D3D11)             | 4
            AMD Radeon 780M (radeonsi, gfx1103_r1, LLVM 18.1.8, DRM 3.57)                           | 6
            """)
    void readsWhatThePcReports(String detected, int tier) {
        assertThat(gpus.best(List.of(detected))).as(detected).hasValueSatisfying(m -> assertThat(m.tier()).isEqualTo(tier));
    }

    @Test
    void aNotebookWithTwoGpusUsesTheDedicatedOne() {
        assertThat(gpus.best(List.of("Mesa Intel(R) UHD Graphics 630 (CFL GT2)", "NVIDIA GeForce GTX 1650/PCIe/SSE2")))
                .hasValueSatisfying(m -> assertThat(m.name()).contains("1650"));
    }

    @Test
    void aGenericIntegratedRadeonIsUnknown() {
        assertThat(gpus.best(List.of("AMD Radeon Graphics (radeonsi, renoir, LLVM 18.1.8)"))).isEmpty();
    }

    @Test
    void expandsTheSlashShorthand() {
        assertThat(GpuMatcher.expandShorthand("gtx 1060/970")).isEqualTo("gtx 1060/gtx 970");
        assertThat(GpuMatcher.expandShorthand("rx 570 or 580")).isEqualTo("rx 570 or rx 580");
    }
}
