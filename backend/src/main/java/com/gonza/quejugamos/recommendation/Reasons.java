package com.gonza.quejugamos.recommendation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Arma las razones de una recomendacion, en el tono de la app. Las decide el motor con reglas, no un LLM. */
final class Reasons {

    /** Desde aca un juego jugado cuenta como "parecido" al candidato. */
    static final double SIMILAR_GAME_THRESHOLD = 0.5;
    static final int SIMILAR_GAME_MIN_MINUTES = 120;
    static final double FAVOURITE_TAG_WEIGHT = 0.35;
    static final double PRAISE_RATIO = 0.85;

    private Reasons() {
    }

    static List<String> build(List<Player> players, Candidate c, Map<Long, Double> perPlayer) {
        return build(players, c, perPlayer, Map.of());
    }

    static List<String> build(List<Player> players, Candidate c, Map<Long, Double> perPlayer, Map<Long, HardwareFit> fits) {
        boolean group = players.size() > 1;
        List<String> out = new ArrayList<>();
        similarGame(players, c, group).ifPresent(out::add);
        favouriteTags(players, c, group).ifPresent(out::add);
        hardware(players, fits, group).ifPresent(out::add);
        cost(players, c, group, out);
        modes(c, out);
        praise(c).ifPresent(out::add);
        if (group) {
            List<Player> unconvinced = players.stream()
                    .filter(p -> perPlayer.get(p.userId()) < RecommendationEngine.LOW_PLAYER_AFFINITY)
                    .toList();
            if (!unconvinced.isEmpty()) {
                out.add("Puede no convencer a " + names(unconvinced));
            }
        }
        return out;
    }

    /** "Parecido a Vampire Survivors (47 horas)": el juego jugado mas parecido, de quien sea en el grupo. */
    private static Optional<String> similarGame(List<Player> players, Candidate c, boolean group) {
        if (c.tags().isEmpty()) {
            return Optional.empty();
        }
        Player bestPlayer = null;
        OwnedGameStats bestGame = null;
        double bestSimilarity = SIMILAR_GAME_THRESHOLD;
        for (Player p : players) {
            for (OwnedGameStats g : p.library().values()) {
                if (g.gameId() == c.gameId() || g.minutes() < SIMILAR_GAME_MIN_MINUTES || g.tags().isEmpty()) {
                    continue;
                }
                double similarity = g.tags().cosine(c.tags());
                if (similarity > bestSimilarity
                        || (similarity == bestSimilarity && bestGame != null && g.minutes() > bestGame.minutes())) {
                    bestSimilarity = similarity;
                    bestGame = g;
                    bestPlayer = p;
                }
            }
        }
        if (bestGame == null) {
            return Optional.empty();
        }
        String hours = hours(bestGame.minutes());
        return Optional.of(group
                ? "Parecido a " + bestGame.name() + ", que " + bestPlayer.displayName() + " jugó " + hours
                : "Parecido a " + bestGame.name() + " (" + hours + ")");
    }

    private static Optional<String> favouriteTags(List<Player> players, Candidate c, boolean group) {
        List<String> tags = c.tags().weights().keySet().stream()
                .filter(t -> averageTagWeight(players, t) >= FAVOURITE_TAG_WEIGHT)
                .sorted(Comparator.comparingDouble((String t) -> averageTagWeight(players, t)).reversed()
                        .thenComparing(Comparator.naturalOrder()))
                .limit(3)
                .toList();
        if (tags.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of((group ? "Tiene lo que más juegan: " : "Tiene lo que más jugás: ") + String.join(", ", tags));
    }

    /** Si corre en la PC de cada uno (D-17). Sin PC conocida o sin requisitos, no dice nada. */
    private static Optional<String> hardware(List<Player> players, Map<Long, HardwareFit> fits, boolean group) {
        List<Player> known = players.stream()
                .filter(p -> fits.containsKey(p.userId()) && fits.get(p.userId()).fit() != HardwareFit.Fit.UNKNOWN)
                .toList();
        if (known.isEmpty()) {
            return Optional.empty();
        }
        if (!group) {
            HardwareFit f = fits.get(known.get(0).userId());
            return Optional.of(switch (f.fit()) {
                case RUNS -> f.needs().gpuLabel() != null && f.hardware().gpuLabel() != null
                        ? "Corre en tu PC (pide " + f.needs().gpuLabel() + " y tenés " + f.hardware().gpuLabel() + ")"
                        : "Corre en tu PC";
                case TIGHT -> "Puede andar justo en tu PC: " + shortfall(f);
                default -> "Tu PC no llega: " + shortfall(f);
            });
        }
        List<Player> no = known.stream().filter(p -> fits.get(p.userId()).fit() == HardwareFit.Fit.NO).toList();
        if (!no.isEmpty()) {
            HardwareFit first = fits.get(no.get(0).userId());
            String what = first.limiting() == HardwareFit.Part.GPU && first.needs().gpuLabel() != null
                    ? " (pide " + first.needs().gpuLabel() + ")" : "";
            return Optional.of((no.size() == 1 ? "La PC de " + names(no) + " no llega" : "Las PCs de " + names(no) + " no llegan") + what);
        }
        List<Player> tight = known.stream().filter(p -> fits.get(p.userId()).fit() == HardwareFit.Fit.TIGHT).toList();
        if (!tight.isEmpty()) {
            return Optional.of((tight.size() == 1 ? "En la PC de " : "En las PCs de ") + names(tight) + " puede andar justo");
        }
        return Optional.of(known.size() == players.size() ? "Corre en las PCs de todos" : "Corre en las PCs de " + names(known));
    }

    /** Que le falta a la PC, en palabras. */
    private static String shortfall(HardwareFit f) {
        return switch (f.limiting()) {
            case GPU -> "pide " + f.needs().gpuLabel() + " y tenés " + f.hardware().gpuLabel();
            case CPU -> "el procesador está por debajo de lo que pide";
            case RAM -> "pide " + gigabytes(f.needs().ramMb()) + " de RAM y tenés " + gigabytes(f.hardware().ramMb());
        };
    }

    private static String gigabytes(int mb) {
        return mb % 1024 == 0 ? (mb / 1024) + " GB" : String.format(Locale.ROOT, "%.1f GB", mb / 1024.0).replace('.', ',');
    }

    private static void cost(List<Player> players, Candidate c, boolean group, List<String> out) {
        List<Player> owners = players.stream().filter(p -> p.owns(c.gameId())).toList();
        boolean barelyPlayed = owners.stream()
                .allMatch(p -> p.library().get(c.gameId()).minutes() <= RecommendationEngine.NEW_GAME_MAX_MINUTES);
        if (!group) {
            if (!owners.isEmpty()) {
                out.add(barelyPlayed ? "Ya lo tenés y casi no lo jugaste"
                        : "Ya lo tenés: le dedicaste " + hours(owners.get(0).library().get(c.gameId()).minutes()));
                return;
            }
        } else if (owners.size() == players.size()) {
            out.add(barelyPlayed ? "Lo tienen todos y casi no lo jugaron" : "Lo tienen todos: se puede jugar ya");
            return;
        } else if (!owners.isEmpty()) {
            out.add(names(owners) + (owners.size() == 1 ? " ya lo tiene" : " ya lo tienen"));
        }
        if (c.free()) {
            out.add("Gratis");
            return;
        }
        if (c.priceUsdCents() != null) {
            String price = usd(c.priceUsdCents());
            if (c.priceArs() != null) {
                price += " · ≈ " + ars(c.priceArs()) + " con impuestos";
            }
            if (group && !owners.isEmpty()) {
                price += " cada uno de los que no lo tienen";
            }
            out.add(price);
            if (c.discountPercent() != null && c.discountPercent() > 0) {
                out.add("En oferta: -" + c.discountPercent() + "%");
            }
        }
    }

    private static void modes(Candidate c, List<String> out) {
        if (c.modes().coopOnline() && c.modes().pvpOnline()) {
            out.add("Cooperativo y PvP online");
        } else if (c.modes().coopOnline()) {
            out.add("Cooperativo online");
        } else if (c.modes().pvpOnline()) {
            out.add("PvP online");
        } else if (c.modes().multiplayer()) {
            out.add("Multijugador");
        }
    }

    private static Optional<String> praise(Candidate c) {
        int total = c.totalReviews();
        if (total < RecommendationEngine.MIN_REVIEWS_FOR_UNOWNED) {
            return Optional.empty();
        }
        double ratio = c.positiveReviews() / (double) total;
        if (ratio < PRAISE_RATIO) {
            return Optional.empty();
        }
        return Optional.of(Math.round(ratio * 100) + "% de reseñas positivas (" + thousands(total) + ")");
    }

    private static double averageTagWeight(List<Player> players, String tag) {
        return players.stream().mapToDouble(p -> p.taste().tagWeight(tag)).average().orElse(0);
    }

    private static String names(List<Player> players) {
        List<String> names = players.stream().map(Player::displayName).toList();
        if (names.size() == 1) {
            return names.get(0);
        }
        return String.join(", ", names.subList(0, names.size() - 1)) + " y " + names.get(names.size() - 1);
    }

    static String hours(int minutes) {
        long h = Math.round(minutes / 60.0);
        return h == 1 ? "1 hora" : thousands(h) + " horas";
    }

    static String usd(int cents) {
        return String.format(Locale.ROOT, "US$ %d,%02d", cents / 100, cents % 100);
    }

    static String ars(long pesos) {
        return "$ " + thousands(pesos);
    }

    static String thousands(long n) {
        return String.format(Locale.ROOT, "%,d", n).replace(',', '.');
    }
}
