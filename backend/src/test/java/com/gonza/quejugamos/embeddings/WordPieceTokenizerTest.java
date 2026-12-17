package com.gonza.quejugamos.embeddings;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class WordPieceTokenizerTest {

    // Vocabulario chico y a mano: prueba el algoritmo sin el modelo real.
    static final WordPieceTokenizer T = new WordPieceTokenizer(Map.ofEntries(
            Map.entry("[PAD]", 0), Map.entry("[UNK]", 1), Map.entry("[CLS]", 2), Map.entry("[SEP]", 3),
            Map.entry("hello", 10), Map.entry("world", 11), Map.entry("un", 12), Map.entry("##aff", 13),
            Map.entry("##able", 14), Map.entry(",", 15), Map.entry("!", 16), Map.entry("cafe", 17),
            Map.entry("$", 18), Map.entry("5", 19)));

    @Test
    void wrapsTheTextInClsAndSep() {
        assertThat(T.encode("Hello World", 32)).containsExactly(2, 10, 11, 3);
    }

    @Test
    void splitsAWordIntoTheLongestKnownPieces() {
        assertThat(T.encode("unaffable", 32)).containsExactly(2, 12, 13, 14, 3);
    }

    @Test
    void punctuationIsItsOwnToken() {
        assertThat(T.encode("hello, world!", 32)).containsExactly(2, 10, 15, 11, 16, 3);
    }

    @Test
    void lowercasesAndStripsAccents() {
        assertThat(T.encode("CAFÉ", 32)).containsExactly(2, 17, 3);
    }

    @Test
    void asciiSymbolsCountAsPunctuationLikeBert() {
        assertThat(T.encode("$5", 32)).containsExactly(2, 18, 19, 3);
    }

    @Test
    void aWordThatCannotBeSplitIsOneUnknownToken() {
        // "helloz" parte en "hello" + "##z", pero "##z" no esta: toda la palabra es [UNK], no "hello" + [UNK].
        assertThat(T.encode("helloz", 32)).containsExactly(2, 1, 3);
    }

    @Test
    void cutsLongTextButKeepsTheClosingSep() {
        long[] ids = T.encode("hello hello hello hello hello", 4);

        assertThat(ids).containsExactly(2, 10, 10, 3);
    }

    @Test
    void emptyTextIsJustTheMarkers() {
        assertThat(T.encode("   ", 32)).containsExactly(2, 3);
    }
}
