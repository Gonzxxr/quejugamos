package com.gonza.quejugamos.hardware;

import java.util.Locale;
import java.util.Set;

/**
 * Una placa (o un grupo de placas equivalentes) de la tabla curada.
 *
 * @param tier  nivel de rendimiento para juegos, de 1 (integrada muy vieja) a 12 (gama alta actual); 8 = GTX 1060 6 GB
 * @param name  el nombre del grupo en la tabla ("GeForce GTX 680/770/960/1050 Ti/1630")
 * @param label la placa tal como aparecio en el texto, para mostrar ("GTX 960"); en la tabla, igual a {@code name}
 */
public record GpuModel(int tier, String vendor, String name, String label) {

    public GpuModel(int tier, String vendor, String name) {
        this(tier, vendor, name, name);
    }

    /** La misma placa, con la forma en que aparecio en el texto. */
    GpuModel as(String alias) {
        return new GpuModel(tier, vendor, name, pretty(alias));
    }

    private static final Set<String> UPPER = Set.of("gtx", "rtx", "rx", "gt", "gts", "gs", "gso", "hd", "uhd", "mx", "r5", "r7",
            "r9", "xt", "xtx", "gre", "gma", "vii", "nvidia", "amd", "ati", "gb", "mb");

    /** "gtx 1650 super" -> "GTX 1650 Super"; "hd graphics 4400" -> "HD Graphics 4400". */
    static String pretty(String alias) {
        StringBuilder sb = new StringBuilder();
        for (String word : alias.split(" ")) {
            if (word.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            if (UPPER.contains(word)) {
                sb.append(word.toUpperCase(Locale.ROOT));
            } else if (word.equals("geforce")) {
                sb.append("GeForce");
            } else if (Character.isLetter(word.charAt(0)) && word.chars().allMatch(Character::isLetter)) {
                sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            } else {
                sb.append(word.toUpperCase(Locale.ROOT));
            }
        }
        return sb.toString();
    }
}
