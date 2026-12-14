package com.gonza.quejugamos.hardware;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Nivel de un procesador para juegos, en la misma escala aproximada que las placas (1 a 12), con reglas y no con una
 * tabla: los requisitos nombran los procesadores de mil formas ("i5-4460", "Core i5 4th gen", "Ryzen 5 1600",
 * "2.5 GHz Dual Core") y la numeracion de Intel y AMD ya dice la generacion y la gama (D-17).
 *
 * <p>Intel Core: nivel por generacion + gama (i3 0, i5 +1, i7 +2, i9 +3); los de bajo consumo (U, Y) uno menos.
 * Ryzen: nivel por serie + la misma gama. Los genericos ("dual core", "quad core", solo GHz) son niveles bajos.
 */
public final class CpuRating {

    /** Subir al cambiar las reglas: los niveles guardados se recalculan (ver GpuMatcher#version). */
    static final int RULES_VERSION = 2;
    static final int MIN_TIER = 1;
    static final int MAX_TIER = 12;

    private static final Pattern CORE_ULTRA = Pattern.compile("core ultra ([579])(?: ?(\\d)\\d{2}[a-z]*)?");
    private static final Pattern INTEL_CORE = Pattern.compile("(?<![a-z0-9])(?:core )?i([3579])(?: ?(\\d{3,5})([a-z]*))?(?![0-9])");
    private static final Pattern RYZEN = Pattern.compile("ryzen ?(?:threadripper )?([3579])(?: (?:pro )?(\\d)\\d{3}([a-z0-9]*))?");
    private static final Pattern FX = Pattern.compile("(?<![a-z])fx ?(\\d)\\d{3}");
    private static final Pattern A_SERIES = Pattern.compile("(?<![a-z0-9])a(4|6|8|10|12) ?\\d{4}");
    private static final Pattern ATHLON_MODERN = Pattern.compile("athlon (?:gold |silver )?(?:pro )?\\d{3,4}g");
    private static final Pattern PENTIUM_MODERN = Pattern.compile("pentium (?:gold|g ?\\d{4})");
    private static final Pattern CORES = Pattern.compile(
            "(?<![a-z])(dual|2|quad|4|six|hexa|6|eight|octa|8)[ -]?(?:core|cores|nucleos|núcleos)");

    private CpuRating() {
    }

    /** El nivel minimo que pide un requisito; si nombra alternativas, alcanza con la mas baja. */
    public static OptionalInt requirement(String raw) {
        List<Integer> all = rateAll(raw);
        return all.isEmpty() ? genericOrEmpty(raw) : OptionalInt.of(clamp(all.stream().mapToInt(Integer::intValue).min().orElseThrow()));
    }

    /** Las reglas suman y restan (generacion + gama - bajo consumo): el resultado siempre queda dentro de la escala. */
    static int clamp(int tier) {
        return Math.max(MIN_TIER, Math.min(MAX_TIER, tier));
    }

    /** El nivel del procesador de la PC (por ejemplo "12th Gen Intel(R) Core(TM) i5-12400F"). */
    public static OptionalInt ofDetected(String raw) {
        List<Integer> all = rateAll(raw);
        return all.isEmpty() ? genericOrEmpty(raw) : OptionalInt.of(clamp(all.stream().mapToInt(Integer::intValue).max().orElseThrow()));
    }

    static List<Integer> rateAll(String raw) {
        String text = Text.normalize(raw);
        List<Integer> out = new ArrayList<>();

        Matcher m = CORE_ULTRA.matcher(text);
        while (m.find()) {
            out.add(9 + (m.group(1).equals("5") ? 0 : 1));
        }
        text = CORE_ULTRA.matcher(text).replaceAll(" ");

        m = INTEL_CORE.matcher(text);
        while (m.find()) {
            int family = Integer.parseInt(m.group(1));
            String number = m.group(2);
            if (number == null) {
                // "Core i5" sin modelo: se asume una generacion vieja (los requisitos genericos suelen ser antiguos).
                out.add(2 + familyBonus(family));
                continue;
            }
            int generation = number.length() == 3 ? 1 : number.length() == 4 ? number.charAt(0) - '0' : Integer.parseInt(number.substring(0, 2));
            String suffix = m.group(3) == null ? "" : m.group(3);
            out.add(intelGeneration(generation) + familyBonus(family) - (lowPower(suffix) ? 1 : 0));
        }

        m = RYZEN.matcher(text);
        while (m.find()) {
            int family = Integer.parseInt(m.group(1));
            if (m.group(2) == null) {
                out.add(4 + familyBonus(family));
                continue;
            }
            String suffix = m.group(3) == null ? "" : m.group(3);
            out.add(ryzenSeries(m.group(2).charAt(0) - '0') + familyBonus(family) - (lowPower(suffix) ? 1 : 0));
        }

        m = FX.matcher(text);
        while (m.find()) {
            out.add(m.group(1).charAt(0) >= '8' ? 3 : 2);
        }
        m = A_SERIES.matcher(text);
        while (m.find()) {
            out.add(switch (m.group(1)) {
                case "4", "6" -> 1;
                default -> 2;
            });
        }
        if (ATHLON_MODERN.matcher(text).find() || PENTIUM_MODERN.matcher(text).find()) {
            out.add(3);
        }
        if (text.contains("xeon e3")) {
            out.add(4);
        }
        if (text.contains("core 2 quad") || text.contains("core2 quad") || text.matches(".*(?<![a-z0-9])q(6600|8200|8400|9300|9400|9550|9650)(?![0-9]).*")
                || text.contains("phenom ii x4") || text.contains("phenom ii x6") || text.contains("athlon ii x4")) {
            out.add(2);
        }
        if (text.contains("core 2 duo") || text.contains("core2 duo") || text.contains("athlon 64") || text.contains("athlon ii x2")
                || text.contains("pentium 4") || text.contains("pentium d") || text.contains("pentium dual") || text.contains("celeron")
                || text.contains("atom") || text.matches(".*(?<![a-z])phenom(?! ii).*") || text.contains("core duo")) {
            out.add(1);
        }
        return out;
    }

    private static OptionalInt genericOrEmpty(String raw) {
        String text = Text.normalize(raw);
        Matcher m = CORES.matcher(text);
        if (m.find()) {
            return OptionalInt.of(switch (m.group(1)) {
                case "dual", "2" -> 1;
                case "quad", "4" -> 2;
                case "six", "hexa", "6" -> 4;
                default -> 5;
            });
        }
        if (text.matches(".*\\d(?:[.,]\\d+)? ?ghz.*") || text.matches(".*\\d{3,4} ?mhz.*")) {
            return OptionalInt.of(1);
        }
        return OptionalInt.empty();
    }

    private static int familyBonus(int family) {
        return switch (family) {
            case 3 -> 0;
            case 5 -> 1;
            case 7 -> 2;
            default -> 3;
        };
    }

    private static boolean lowPower(String suffix) {
        return suffix.startsWith("u") || suffix.startsWith("y");
    }

    /** Generaciones de Intel Core (1.ª = i5-750, 4.ª = i5-4460, 12.ª = i5-12400). */
    private static int intelGeneration(int g) {
        return switch (g) {
            case 1 -> 1;
            case 2, 3 -> 2;
            case 4, 5 -> 3;
            case 6, 7 -> 4;
            case 8, 9 -> 5;
            case 10, 11 -> 6;
            case 12 -> 8;
            default -> g > 12 ? 9 : 1;
        };
    }

    /** Series de Ryzen (1000 = Zen, 5000 = Zen 3, 7000 = Zen 4, 9000 = Zen 5; 4000/8000 son APU y notebooks). */
    private static int ryzenSeries(int s) {
        return switch (s) {
            case 1, 2 -> 4;
            case 3, 4 -> 5;
            case 5, 6 -> 7;
            case 7, 8 -> 8;
            default -> 9;
        };
    }
}
