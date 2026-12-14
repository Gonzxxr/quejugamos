package com.gonza.quejugamos.hardware;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

/**
 * Reconoce placas de video en texto libre con la tabla curada {@code hardware/gpus.csv} (D-17).
 *
 * <p>Sirve para los dos lados: los requisitos de la tienda ("NVIDIA GeForce GTX 660 or AMD R9 270") y lo que informa
 * la PC del usuario ("ANGLE (NVIDIA, NVIDIA GeForce RTX 3060 Direct3D11 ...)").
 */
public final class GpuMatcher {

    /**
     * Subir al cambiar las reglas de reconocimiento (no la tabla, que ya cuenta sola): junto con la tabla y las reglas
     * de procesadores forma la version con la que se guardan los niveles, y si cambia se recalculan (ver RequirementTiers).
     */
    static final int RULES_VERSION = 2;

    /** "GTX 1060/970" quiere decir "GTX 1060 o GTX 970": se repite el prefijo antes de buscar. */
    private static final Pattern SHORTHAND = Pattern.compile(
            "(?<![a-z0-9])(gtx|rtx|rx|r9|r7|hd|gt|gts) ?(\\d{3,4})( ?(?:/|,|or|o) ?)(\\d{3,4})(?![0-9a-z])");
    private static final Pattern LAPTOP = Pattern.compile("(?<![a-z])(laptop|mobile|max q)(?![a-z])");
    private static final Pattern INTEGRATED = Pattern.compile("(?<![a-z])(integrated|onboard|integrada)(?![a-z])");
    private static final Pattern ANY = Pattern.compile("(?<![a-z])any (card|gpu|graphics|video)");
    private static final Pattern INTEL_GENERIC = Pattern.compile("intel (hd |uhd )?graphics");
    private static final Pattern VRAM = Pattern.compile(
            "(\\d+(?:[.,]\\d+)?) ?(gb|mb)(?! ?(?:of )?(?:system )?ram(?! ?\\)))(?! (?:hd|disk|storage|available))");
    private static final Pattern DIRECTX = Pattern.compile("(?:directx|direct3d|dx) ?(12|11|10|9|8|7)");
    private static final Pattern OPENGL = Pattern.compile("open ?gl ?(\\d)");
    private static final Pattern VULKAN = Pattern.compile("vulkan");
    /** Los niveles de los requisitos sin modelo son aproximados: el fabricante "?" lo indica. */
    static final String GENERIC = "?";
    static final GpuModel GENERIC_INTEGRATED = new GpuModel(2, GENERIC, "Integrada (sin modelo)");
    static final GpuModel ANY_CARD = new GpuModel(1, GENERIC, "Cualquier placa");

    private record Alias(Pattern pattern, String text, GpuModel model) {
        int length() {
            return text.length();
        }
    }

    private final List<Alias> aliases;
    private final List<GpuModel> catalog;
    private final int version;

    private GpuMatcher(List<Alias> aliases, int version) {
        this.aliases = aliases;
        this.catalog = aliases.stream().map(Alias::model).distinct()
                .sorted(Comparator.comparingInt(GpuModel::tier).thenComparing(GpuModel::vendor).thenComparing(GpuModel::name))
                .toList();
        this.version = version;
    }

    /** Cambia cuando cambia la tabla: los niveles guardados con otra version se recalculan. */
    public int version() {
        return version;
    }

    /** Todas las placas de la tabla, para elegir a mano si la deteccion se equivoca. */
    public List<GpuModel> catalog() {
        return catalog;
    }

    /** Una placa de la tabla por su nombre exacto (para la eleccion manual). */
    public Optional<GpuModel> byName(String name) {
        return catalog.stream().filter(m -> m.name().equals(name)).findFirst();
    }

    /** La tabla del proyecto. */
    public static GpuMatcher standard() {
        return Holder.INSTANCE;
    }

    private static final class Holder {
        static final GpuMatcher INSTANCE = load();
    }

    private static GpuMatcher load() {
        try (InputStream in = GpuMatcher.class.getResourceAsStream("/hardware/gpus.csv")) {
            if (in == null) {
                throw new IllegalStateException("Falta hardware/gpus.csv");
            }
            byte[] bytes = in.readAllBytes();
            CRC32 crc = new CRC32();
            crc.update(bytes);
            crc.update(RULES_VERSION);
            crc.update(CpuRating.RULES_VERSION);
            List<Alias> list = new ArrayList<>();
            BufferedReader reader = new BufferedReader(new InputStreamReader(new java.io.ByteArrayInputStream(bytes), StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] cols = line.split(";", 4);
                GpuModel model = new GpuModel(Integer.parseInt(cols[0].strip()), cols[1].strip(), cols[2].strip());
                for (String alias : cols[3].split("\\|")) {
                    String a = Text.normalize(alias);
                    list.add(new Alias(compile(a), a, model));
                }
            }
            // Primero las formas mas largas: "gtx 1060 3gb" antes que "gtx 1060", "rx 5700 xt" antes que "rx 5700".
            list.sort(Comparator.comparingInt(Alias::length).reversed());
            return new GpuMatcher(List.copyOf(list), (int) crc.getValue());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Cada espacio del alias admite "con o sin espacio" (GTX660, RX580); los bordes no pueden ser letra ni numero. */
    private static Pattern compile(String alias) {
        String body = Pattern.quote(alias).replace(" ", "\\E ?\\Q");
        return Pattern.compile("(?<![a-z0-9])" + body + "(?![a-z0-9])");
    }

    /** Todas las placas mencionadas, en el orden en que aparecen. */
    public List<GpuModel> findAll(String raw) {
        StringBuilder text = new StringBuilder(expandShorthand(Text.normalize(raw)));
        boolean laptop = LAPTOP.matcher(text).find();
        record Found(int at, GpuModel model) {
        }
        List<Found> found = new ArrayList<>();
        for (Alias alias : aliases) {
            Matcher m = alias.pattern().matcher(text);
            while (m.find()) {
                GpuModel model = alias.model().as(alias.text());
                found.add(new Found(m.start(), laptop ? laptopVersion(model) : model));
                // Se tapa lo encontrado para que una forma mas corta no lo vuelva a contar.
                for (int i = m.start(); i < m.end(); i++) {
                    text.setCharAt(i, ' ');
                }
                m = alias.pattern().matcher(text);
            }
        }
        found.sort(Comparator.comparingInt(Found::at));
        return found.stream().map(Found::model).toList();
    }

    /** Una placa moderna "Laptop GPU" rinde aproximadamente un nivel menos que la de escritorio. */
    private static GpuModel laptopVersion(GpuModel m) {
        return m.tier() >= 7 ? new GpuModel(m.tier() - 1, m.vendor(), m.name() + " (notebook)", m.label() + " Laptop") : m;
    }

    /**
     * El nivel minimo que pide un requisito. Si nombra alternativas ("GTX 660 o R9 270"), alcanza con la mas baja.
     *
     * <p>Si no nombra un modelo, se estima (fabricante "?"): "cualquier placa" 1, "integrada" 2, y si no, por la memoria
     * de video ("2 GB" ~ GTX 660) o por la version de DirectX/OpenGL. Si no hay nada de eso, vacio.
     */
    public Optional<GpuModel> requirement(String raw) {
        List<GpuModel> all = findAll(raw);
        if (!all.isEmpty()) {
            return all.stream().min(Comparator.comparingInt(GpuModel::tier));
        }
        return generic(Text.normalize(raw));
    }

    static Optional<GpuModel> generic(String text) {
        if (text.isEmpty()) {
            return Optional.empty();
        }
        if (ANY.matcher(text).find() || text.startsWith("anything")) {
            return Optional.of(ANY_CARD);
        }
        if (INTEGRATED.matcher(text).find() || INTEL_GENERIC.matcher(text).find()) {
            return Optional.of(GENERIC_INTEGRATED);
        }
        Matcher vram = VRAM.matcher(text);
        if (vram.find()) {
            double amount = Double.parseDouble(vram.group(1).replace(',', '.'));
            int mb = (int) (vram.group(2).equals("gb") ? amount * 1024 : amount);
            return Optional.of(new GpuModel(vramTier(mb), GENERIC, "Placa con " + (mb >= 1024 ? (mb / 1024) + " GB" : mb + " MB")));
        }
        Matcher dx = DIRECTX.matcher(text);
        if (dx.find()) {
            int v = Integer.parseInt(dx.group(1));
            return Optional.of(new GpuModel(switch (v) {
                case 7, 8, 9 -> 1;
                case 10 -> 2;
                case 11 -> 3;
                default -> 4;
            }, GENERIC, "Placa compatible con DirectX " + v));
        }
        Matcher gl = OPENGL.matcher(text);
        if (gl.find()) {
            int v = Integer.parseInt(gl.group(1));
            return Optional.of(new GpuModel(v >= 4 ? 3 : v == 3 ? 2 : 1, GENERIC, "Placa compatible con OpenGL " + v));
        }
        if (VULKAN.matcher(text).find()) {
            return Optional.of(new GpuModel(4, GENERIC, "Placa compatible con Vulkan"));
        }
        return Optional.empty();
    }

    /** Memoria de video a nivel, conservador (la memoria sola no dice cuanto rinde). */
    private static int vramTier(int mb) {
        if (mb <= 256) {
            return 1;
        }
        if (mb <= 1024) {
            return 2;
        }
        if (mb <= 2048) {
            return 4;
        }
        if (mb <= 3072) {
            return 5;
        }
        if (mb <= 4096) {
            return 6;
        }
        return mb <= 6144 ? 8 : 9;
    }

    /** La mejor placa de la PC (en una notebook con integrada y dedicada, la dedicada). */
    public Optional<GpuModel> best(List<String> detected) {
        return detected.stream()
                .flatMap(d -> findAll(d).stream())
                .max(Comparator.comparingInt(GpuModel::tier));
    }

    public OptionalInt requirementTier(String raw) {
        return requirement(raw).map(m -> OptionalInt.of(m.tier())).orElse(OptionalInt.empty());
    }

    static String expandShorthand(String text) {
        String previous;
        String current = text;
        do {
            previous = current;
            current = SHORTHAND.matcher(current).replaceFirst("$1 $2$3$1 $4");
        } while (!current.equals(previous));
        return current;
    }
}
