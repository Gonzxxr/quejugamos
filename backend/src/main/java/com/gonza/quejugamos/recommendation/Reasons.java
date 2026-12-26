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
    /**
     * Con embeddings (D-41), desde aca un juego jugado cuenta como "parecido": similitud coseno de bge-small entre los
     * dos juegos. 0,5 es "sin relacion" y 0,9 "muy parecido" (ver {@link EmbeddingTaste#LO} y {@link EmbeddingTaste#HI}).
     */
    static final double SIMILAR_GAME_EMBEDDING_THRESHOLD = 0.8;
    /** Un tag es central en el juego si tiene al menos esta parte de los votos de su tag principal (D-41). */
    static final double CORE_TAG_SHARE = 0.3;
    /**
     * Con embeddings, el juego nombrado en "como en X" tiene que parecerse al menos esto al candidato (D-42): por horas
     * solas salia "Warframe ... como en IOSoccer (1.542 horas)".
     */
    static final double ANCHOR_EMBEDDING_FLOOR = 0.7;
    static final int SIMILAR_GAME_MIN_MINUTES = 120;
    static final double FAVOURITE_TAG_WEIGHT = 0.35;
    static final double PRAISE_RATIO = 0.85;

    private Reasons() {
    }

    static List<String> build(List<Player> players, Candidate c, Map<Long, Double> perPlayer) {
        return build(players, c, perPlayer, Map.of(), GameEmbeddings.NONE, TagRarity.UNIFORM);
    }

    static List<String> build(List<Player> players, Candidate c, Map<Long, Double> perPlayer, Map<Long, HardwareFit> fits,
            GameEmbeddings embeddings, TagRarity rarity) {
        boolean group = players.size() > 1;
        List<String> out = new ArrayList<>();
        Optional<String> similar = similarGame(players, c, group, embeddings);
        similar.ifPresent(out::add);
        favouriteTags(players, c, group, rarity, similar.isEmpty(), embeddings).ifPresent(out::add);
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

    /**
     * "Parecido a Vampire Survivors (47 horas)": el juego jugado mas parecido, de quien sea en el grupo. Con el vector
     * del candidato se compara el juego entero (embeddings, D-41): por tags, compartir un tag suelto alcanzaba. Sin
     * vector (todavia no calculado), por tags como antes.
     */
    private static Optional<String> similarGame(List<Player> players, Candidate c, boolean group, GameEmbeddings embeddings) {
        float[] candidateVector = embeddings.get(c.gameId());
        boolean byEmbeddings = candidateVector != null;
        if (!byEmbeddings && c.tags().isEmpty()) {
            return Optional.empty();
        }
        Player bestPlayer = null;
        OwnedGameStats bestGame = null;
        double bestSimilarity = byEmbeddings ? SIMILAR_GAME_EMBEDDING_THRESHOLD : SIMILAR_GAME_THRESHOLD;
        for (Player p : players) {
            for (OwnedGameStats g : p.tasted().values()) {
                if (g.gameId() == c.gameId() || g.minutes() < SIMILAR_GAME_MIN_MINUTES) {
                    continue;
                }
                double similarity;
                if (byEmbeddings) {
                    float[] v = embeddings.get(g.gameId());
                    if (v == null || CandidateFilter.looksLikeSoftware(g.genres())) {
                        continue;
                    }
                    similarity = dot(candidateVector, v);
                } else {
                    if (g.tags().isEmpty()) {
                        continue;
                    }
                    similarity = g.tags().cosine(c.tags());
                }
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
        if (bestPlayer.likesByChoice(bestGame.gameId())) {
            return Optional.of(group
                    ? "Parecido a " + bestGame.name() + ", que le gusta a " + bestPlayer.displayName()
                    : "Porque te gusta " + bestGame.name());
        }
        String hours = hours(bestGame.minutes());
        return Optional.of(group
                ? "Parecido a " + bestGame.name() + ", que " + bestPlayer.displayName() + " jugó " + hours
                : "Parecido a " + bestGame.name() + " (" + hours + ")");
    }

    /**
     * "Tiene lo que más jugás: Survival, como en The Forest (25 horas)": tags que le gustan a la persona (o al grupo),
     * centrales en el juego por votos crudos (D-41) y que no estan en medio catalogo (D-42: "Action" o "Indie" no
     * dicen nada). Se ordenan por gusto x peso en el juego x rareza, asi va primero lo que distingue a la persona.
     * Si no hay ya un "Parecido a", se nombra el juego jugado de donde sale ese gusto.
     */
    private static Optional<String> favouriteTags(List<Player> players, Candidate c, boolean group, TagRarity rarity,
            boolean withAnchor, GameEmbeddings embeddings) {
        Map<String, Double> core = c.rawTags().weights();
        List<String> tags = core.keySet().stream()
                .filter(t -> core.get(t) >= CORE_TAG_SHARE && !rarity.broad(t)
                        && averageTagWeight(players, t) >= FAVOURITE_TAG_WEIGHT)
                .sorted(Comparator.comparingDouble((String t) -> averageTagWeight(players, t) * core.get(t) * rarity.weight(t))
                        .reversed().thenComparing(Comparator.naturalOrder()))
                .limit(3)
                .toList();
        if (tags.isEmpty()) {
            return Optional.empty();
        }
        // Con favoritos (D-50) no sabemos cuanto juega: se habla de lo que le gusta.
        boolean chosen = players.stream().anyMatch(Player::usesFavorites);
        String text = (chosen ? (group ? "Tiene lo que les gusta: " : "Tiene lo que te gusta: ")
                : (group ? "Tiene lo que más juegan: " : "Tiene lo que más jugás: ")) + String.join(", ", tags);
        if (withAnchor) {
            text += anchor(players, c, tags, group, embeddings);
        }
        return Optional.of(text);
    }

    /**
     * ", como en The Forest (25 horas)": de los juegos jugados que tienen alguno de esos tags como central (votos crudos:
     * con el peso por rareza, "Trading", un detalle de Counter-Strike 2, lo volvia el ancla de un simulador de
     * supermercado), el que mas se parece al candidato por embeddings, desde {@value #ANCHOR_EMBEDDING_FLOOR}. Sin
     * vectores, el que mas aporta esos tags al gusto (horas en logaritmo por cuanto los tiene). Vacio si no hay ninguno.
     */
    private static String anchor(List<Player> players, Candidate c, List<String> tags, boolean group, GameEmbeddings embeddings) {
        float[] candidateVector = embeddings.get(c.gameId());
        Player bestPlayer = null;
        OwnedGameStats bestGame = null;
        double bestScore = 0;
        for (Player p : players) {
            for (OwnedGameStats g : p.tasted().values()) {
                if (g.gameId() == c.gameId() || g.minutes() < SIMILAR_GAME_MIN_MINUTES) {
                    continue;
                }
                Map<String, Double> raw = g.rawTags().weights();
                double overlap = tags.stream().mapToDouble(t -> raw.getOrDefault(t, 0.0))
                        .filter(w -> w >= CORE_TAG_SHARE).sum();
                if (overlap == 0) {
                    continue;
                }
                double score;
                if (candidateVector != null) {
                    float[] v = embeddings.get(g.gameId());
                    if (v == null || CandidateFilter.looksLikeSoftware(g.genres())) {
                        continue;
                    }
                    score = dot(candidateVector, v);
                    if (score < ANCHOR_EMBEDDING_FLOOR) {
                        continue;
                    }
                } else {
                    score = Math.log1p(g.hours()) * overlap;
                }
                if (score > bestScore) {
                    bestScore = score;
                    bestGame = g;
                    bestPlayer = p;
                }
            }
        }
        if (bestGame == null) {
            return "";
        }
        if (bestPlayer.likesByChoice(bestGame.gameId())) {
            return ", como " + bestGame.name() + (group ? ", que le gusta a " + bestPlayer.displayName() : "");
        }
        String hours = hours(bestGame.minutes());
        return group
                ? ", como en " + bestGame.name() + ", que " + bestPlayer.displayName() + " jugó " + hours
                : ", como en " + bestGame.name() + " (" + hours + ")";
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

    private static double dot(float[] a, float[] b) {
        double sum = 0;
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            sum += a[i] * b[i];
        }
        return sum;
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
