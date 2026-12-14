package com.gonza.quejugamos.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HtmlTextTest {

    @Test
    void nullAndBlankBecomeEmpty() {
        assertThat(HtmlText.toPlainText(null, 100)).isEmpty();
        assertThat(HtmlText.toPlainText("   ", 100)).isEmpty();
        assertThat(HtmlText.toPlainText("<p>  </p>", 100)).isEmpty();
    }

    @Test
    void plainTextPassesThrough() {
        assertThat(HtmlText.toPlainText("Un juego simple", 100)).isEqualTo("Un juego simple");
    }

    @Test
    void stripsTagsAndDecodesEntities() {
        assertThat(HtmlText.toPlainText("<b>Rock &amp; Roll</b> &quot;en vivo&quot; &lt;3", 200))
                .isEqualTo("Rock & Roll \"en vivo\" <3");
    }

    @Test
    void paragraphsAndBreaksBecomeLines() {
        assertThat(HtmlText.toPlainText("<p>Primero</p><p>Segundo<br>Tercero</p>", 200))
                .isEqualTo("Primero\nSegundo\nTercero");
    }

    @Test
    void listItemsGetABulletEachOnItsOwnLine() {
        assertThat(HtmlText.toPlainText("<ul><li>Uno</li><li>Dos</li></ul>", 200)).isEqualTo("- Uno\n- Dos");
    }

    @Test
    void headingsAreSeparatedFromTheFollowingText() {
        assertThat(HtmlText.toPlainText("<h2>Titulo</h2>Texto debajo", 200)).isEqualTo("Titulo\nTexto debajo");
    }

    @Test
    void imagesScriptsAndStylesDisappear() {
        String html = "<p>Antes</p><img src='x.png' alt='no deberia verse'/><script>alert(1)</script>"
                + "<style>p{color:red}</style><p>Despues</p>";

        assertThat(HtmlText.toPlainText(html, 200)).isEqualTo("Antes\nDespues");
    }

    @Test
    void anImageOnlyParagraphLeavesNoEmptyLines() {
        String html = "<p><span><img src='a.png'/></span></p><p>   </p><p>Texto</p>";

        assertThat(HtmlText.toPlainText(html, 200)).isEqualTo("Texto");
    }

    @Test
    void collapsesRunsOfWhitespaceAndNonBreakingSpaces() {
        assertThat(HtmlText.toPlainText("<p>uno   \n\n  dos&nbsp;&nbsp;tres</p>", 200)).isEqualTo("uno dos tres");
    }

    @Test
    void keepsAtMostOneBlankLineBetweenBlocks() {
        assertThat(HtmlText.toPlainText("<p>A</p><br><br><br><p>B</p>", 200)).isEqualTo("A\n\nB");
    }

    @Test
    void truncatesToTheMaximumLength() {
        assertThat(HtmlText.toPlainText("abcdefghij", 5)).isEqualTo("abcde");
    }

    @Test
    void truncationNeverSplitsASurrogatePair() {
        // "😀" ocupa dos unidades de char; cortar en medio dejaria un caracter invalido.
        String result = HtmlText.toPlainText("ab😀cd", 3);

        assertThat(result).isEqualTo("ab");
    }

    @Test
    void malformedHtmlDoesNotBreak() {
        assertThat(HtmlText.toPlainText("<p>sin cerrar <b>negrita <i>itálica", 200)).isEqualTo("sin cerrar negrita itálica");
        assertThat(HtmlText.toPlainText("<<>>&&;;", 200)).isNotNull();
    }

    @Test
    void realSteamStyleMarkup() {
        String html = "<p class=\"bb_paragraph\" ><span class=\"bb_img_ctn\"><img class=\"bb_img\" src=\"https://x/y.avif\" "
                + "width=1194 height=78 /></span></p><p class=\"bb_paragraph\" >  </p>"
                + "<p class=\"bb_paragraph\" >For over two decades, <strong>Counter-Strike</strong> has offered an elite experience.</p>";

        assertThat(HtmlText.toPlainText(html, 500)).isEqualTo("For over two decades, Counter-Strike has offered an elite experience.");
    }
}
