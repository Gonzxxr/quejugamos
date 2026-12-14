package com.gonza.quejugamos.common;

import java.util.Set;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeTraversor;
import org.jsoup.select.NodeVisitor;

/** Convierte el HTML que devuelven las plataformas en texto plano legible, para guardarlo y analizarlo. */
public final class HtmlText {

    private static final Set<String> BLOCKS = Set.of(
            "p", "div", "ul", "ol", "li", "h1", "h2", "h3", "h4", "h5", "h6", "tr", "table", "blockquote", "hr");

    private HtmlText() {
    }

    /**
     * @param html      HTML (o texto con entidades); puede ser null
     * @param maxLength largo maximo del resultado, en caracteres
     * @return texto plano, con saltos de linea donde habia parrafos, listas o {@code <br>}; nunca null
     */
    public static String toPlainText(String html, int maxLength) {
        if (html == null || html.isBlank()) {
            return "";
        }
        Document doc = Jsoup.parseBodyFragment(html);
        doc.select("script, style, iframe, noscript").remove();

        StringBuilder out = new StringBuilder();
        NodeTraversor.traverse(new NodeVisitor() {
            @Override
            public void head(Node node, int depth) {
                if (node instanceof TextNode text) {
                    out.append(text.text());
                } else if (node instanceof Element el) {
                    if (el.normalName().equals("br")) {
                        // Cada <br> cuenta: dos seguidos son un corte de parrafo, como se ven en la pagina.
                        out.append('\n');
                    } else if (BLOCKS.contains(el.normalName())) {
                        newline(out);
                    }
                    if (el.normalName().equals("li")) {
                        out.append("- ");
                    }
                }
            }

            @Override
            public void tail(Node node, int depth) {
                if (node instanceof Element el && BLOCKS.contains(el.normalName())) {
                    newline(out);
                }
            }
        }, doc.body());

        return truncate(tidy(out.toString()), maxLength);
    }

    private static void newline(StringBuilder sb) {
        if (!sb.isEmpty() && sb.charAt(sb.length() - 1) != '\n') {
            sb.append('\n');
        }
    }

    /** Limpia espacios sobrantes en cada linea y deja como mucho una linea en blanco seguida. */
    private static String tidy(String raw) {
        StringBuilder sb = new StringBuilder();
        int blank = 0;
        for (String line : raw.replace(' ', ' ').split("\n", -1)) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.equals("-")) {
                blank++;
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(blank > 0 ? "\n\n" : "\n");
            }
            blank = 0;
            sb.append(trimmed);
        }
        return sb.toString();
    }

    private static String truncate(String text, int maxLength) {
        if (text.length() <= maxLength) {
            return text;
        }
        int end = maxLength;
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) {
            end--; // no partir un caracter de dos unidades por la mitad
        }
        return text.substring(0, end).stripTrailing();
    }
}
