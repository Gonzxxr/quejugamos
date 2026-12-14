package com.gonza.quejugamos.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RequirementsParserTest {

    private static final String MIN = "<strong>Minimum:</strong><br><ul class=\"bb_ul\"><li><strong>OS:</strong> Windows® 10<br></li>"
            + "<li><strong>Processor:</strong> 4 hardware CPU threads - Intel® Core™ i5 750 or higher<br></li>"
            + "<li><strong>Memory:</strong> 8 GB RAM<br></li>"
            + "<li><strong>Graphics:</strong> Video card must be 1 GB or more<br></li>"
            + "<li><strong>DirectX:</strong> Version 11<br></li>"
            + "<li><strong>Storage:</strong> 85 GB available space</li></ul>";

    @Test
    void extractsTheStructuredFieldsFromTheMinimumRequirements() {
        Requirements r = RequirementsParser.parse(MIN, null);

        assertThat(r.ramMb()).isEqualTo(8 * 1024);
        assertThat(r.storageMb()).isEqualTo(85 * 1024);
        assertThat(r.osText()).isEqualTo("Windows® 10");
        assertThat(r.cpuText()).contains("i5 750");
        assertThat(r.gpuText()).isEqualTo("Video card must be 1 GB or more");
    }

    @Test
    void theVideoCardMemoryIsNotMistakenForSystemRam() {
        // "1 GB" aparece en la linea de graficos; la RAM sale solo de la linea Memory.
        assertThat(RequirementsParser.parse(MIN, null).ramMb()).isEqualTo(8192);
    }

    @Test
    void keepsTheCleanRawTextOfBothLevels() {
        Requirements r = RequirementsParser.parse(MIN, "<strong>Recommended:</strong><ul><li><strong>Memory:</strong> 16 GB RAM</li></ul>");

        assertThat(r.rawMinimum()).startsWith("Minimum:").contains("- Memory: 8 GB RAM").doesNotContain("<");
        assertThat(r.rawRecommended()).contains("16 GB RAM");
    }

    @Test
    void noRequirementsAtAllIsNull() {
        assertThat(RequirementsParser.parse(null, null)).isNull();
        assertThat(RequirementsParser.parse("", "  ")).isNull();
        assertThat(RequirementsParser.parse("<strong>Minimum:</strong>", null)).isNull();
    }

    @Test
    void onlyRecommendedStillProducesRawText() {
        Requirements r = RequirementsParser.parse(null, "<ul><li><strong>Memory:</strong> 16 GB RAM</li></ul>");

        assertThat(r.rawMinimum()).isNull();
        assertThat(r.rawRecommended()).contains("16 GB");
        assertThat(r.ramMb()).isNull();
    }

    @Test
    void unstructuredTextKeepsOnlyTheRawText() {
        Requirements r = RequirementsParser.parse("Minimum: any modern PC with 4GB of RAM", null);

        assertThat(r.rawMinimum()).contains("4GB");
        assertThat(r.ramMb()).isNull();
        assertThat(r.cpuText()).isNull();
    }

    @Test
    void understandsMegabytesDecimalsAndTerabytes() {
        assertThat(RequirementsParser.toMegabytes("512 MB RAM")).isEqualTo(512);
        assertThat(RequirementsParser.toMegabytes("1.5 GB")).isEqualTo(1536);
        assertThat(RequirementsParser.toMegabytes("1,5 GB")).isEqualTo(1536);
        assertThat(RequirementsParser.toMegabytes("2 TB")).isEqualTo(2 * 1024 * 1024);
        assertThat(RequirementsParser.toMegabytes("8gb")).isEqualTo(8192);
    }

    @Test
    void anUnrecognisedAmountIsNull() {
        assertThat(RequirementsParser.toMegabytes("depends on your system")).isNull();
        assertThat(RequirementsParser.toMegabytes(null)).isNull();
        assertThat(RequirementsParser.toMegabytes("")).isNull();
    }

    @Test
    void alternativeLabelsAreRecognised() {
        String html = "<ul><li><strong>Hard Drive:</strong> 20 GB</li><li><strong>Video Card:</strong> GTX 760</li>"
                + "<li><strong>CPU:</strong> Core i3</li><li><strong>RAM:</strong> 4 GB</li></ul>";

        Requirements r = RequirementsParser.parse(html, null);

        assertThat(r.storageMb()).isEqualTo(20 * 1024);
        assertThat(r.gpuText()).isEqualTo("GTX 760");
        assertThat(r.cpuText()).isEqualTo("Core i3");
        assertThat(r.ramMb()).isEqualTo(4096);
    }
}
