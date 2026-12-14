package com.gonza.quejugamos.catalog;

import com.gonza.quejugamos.common.HtmlText;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/** Extrae los requisitos de PC del HTML de la tienda. Tolerante: lo que no se entiende queda en null. */
public final class RequirementsParser {

    private static final int RAW_MAX = 4000;
    private static final Pattern BARE_HEADING = Pattern.compile("^\\s*(minimum|recommended)\\s*:?\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern SIZE = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(GB|MB|TB)", Pattern.CASE_INSENSITIVE);

    private RequirementsParser() {
    }

    /** @return null si no hay requisitos de ningun tipo */
    public static Requirements parse(String minimumHtml, String recommendedHtml) {
        String rawMin = withoutBareHeading(HtmlText.toPlainText(minimumHtml, RAW_MAX));
        String rawRec = withoutBareHeading(HtmlText.toPlainText(recommendedHtml, RAW_MAX));
        if (rawMin.isEmpty() && rawRec.isEmpty()) {
            return null;
        }

        String ram = null;
        String storage = null;
        String cpu = null;
        String gpu = null;
        String os = null;
        if (minimumHtml != null) {
            for (Element li : Jsoup.parseBodyFragment(minimumHtml).select("li")) {
                Element strong = li.selectFirst("strong");
                if (strong == null) {
                    continue;
                }
                String label = strong.text().replace(":", "").strip().toLowerCase();
                String value = li.text().substring(Math.min(li.text().length(), strong.text().length())).strip();
                if (value.isEmpty()) {
                    continue;
                }
                switch (label) {
                    case "memory", "ram" -> ram = value;
                    case "storage", "hard drive", "hard disk space", "disk space", "hdd" -> storage = value;
                    case "processor", "cpu" -> cpu = value;
                    case "graphics", "video card", "gpu" -> gpu = value;
                    case "os", "operating system" -> os = value;
                    default -> {
                    }
                }
            }
        }
        return new Requirements(
                toMegabytes(ram),
                toMegabytes(storage),
                cpu,
                gpu,
                os,
                rawMin.isEmpty() ? null : rawMin,
                rawRec.isEmpty() ? null : rawRec);
    }

    /** Hay fichas cuyo unico contenido es el titulo "Minimum:" sin ningun requisito: eso es "sin datos". */
    private static String withoutBareHeading(String text) {
        return BARE_HEADING.matcher(text).matches() ? "" : text;
    }

    /** "8 GB RAM" a 8192; "512 MB" a 512; si no hay una cantidad reconocible, null. */
    static Integer toMegabytes(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = SIZE.matcher(text);
        if (!m.find()) {
            return null;
        }
        double amount = Double.parseDouble(m.group(1).replace(',', '.'));
        double mb = switch (m.group(2).toUpperCase()) {
            case "TB" -> amount * 1024 * 1024;
            case "GB" -> amount * 1024;
            default -> amount;
        };
        return mb > Integer.MAX_VALUE ? null : (int) Math.round(mb);
    }
}
