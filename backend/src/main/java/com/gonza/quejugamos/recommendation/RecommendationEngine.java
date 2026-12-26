package com.gonza.quejugamos.recommendation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Motor de recomendacion nivel 1: juegos <b>nuevos</b> para probar, solo o en grupo. Es codigo puro (no toca la
 * base ni la red) para poder probarlo con casos armados a mano.
 *
 * <p>Que entra:
 * <ul>
 *   <li>es un juego jugable ({@link CandidateFilter}) y, para un grupo, se juega online;</li>
 *   <li>es nuevo: en grupo, ningun integrante le dedico mas de {@value #NEW_GAME_MAX_MINUTES} minutos; solo, no lo tenes;</li>
 *   <li>respeta el modo pedido (coop o PvP) y el presupuesto de cada integrante que tenga que comprarlo;</li>
 *   <li>si nadie del grupo lo tiene, tiene que estar bien valorado (evita recomendar relleno de la tienda).</li>
 * </ul>
 *
 * <p>Puntaje: la afinidad de cada jugador (70% similitud de tags, 30% generos), combinada para el grupo como
 * {@code 0,5 x promedio + 0,5 x minimo} (gana lo que le gusta a todos, no lo que le encanta a uno), y despues
 * {@code 80% afinidad del grupo + 20% calidad}. Por ultimo se eligen 3 penalizando la superposicion de tags con
 * lo ya elegido, para que no salgan tres juegos casi iguales.
 */
public final class RecommendationEngine {

    /** El mismo umbral que la metrica principal: mas de 2 horas jugadas ya no es "nuevo". */
    static final int NEW_GAME_MAX_MINUTES = 120;
    static final double TAG_WEIGHT = 0.7;
    static final double GENRE_WEIGHT = 0.3;
    static final double AFFINITY_SHARE = 0.8;
    static final double QUALITY_SHARE = 0.2;
    static final double DIVERSITY_PENALTY = 0.5;
    /**
     * Con embeddings (D-29), el gusto es mitad tags, mitad embeddings, y la popularidad pesa una parte chica. Se eligieron
     * con la evaluacion offline ({@link OfflineEvaluation}): sacandole un juego que alguien jugo mucho, esta mezcla lo
     * pone mas arriba que el puntaje anterior, tanto contra todo el catalogo como contra juegos igual de populares.
     */
    static final double EMBEDDING_SHARE = 0.5;
    static final double POPULARITY_SHARE = 0.2;
    /** Con 300.000 reseñas, la popularidad vale 1. */
    static final int POPULARITY_REF_REVIEWS = 300_000;
    static final int MIN_REVIEWS_FOR_UNOWNED = 500;
    static final double MIN_QUALITY_FOR_UNOWNED = 0.65;
    /** Debajo de esto se avisa que el juego puede no convencer a ese integrante. */
    static final double LOW_PLAYER_AFFINITY = 0.2;

    private RecommendationEngine() {
    }

    public static List<ScoredGame> recommend(
            List<Player> players, List<Candidate> candidates, RecommendationFilters filters, int count) {
        return recommend(players, candidates, filters, count, SocialProof.NONE);
    }

    /** @param proof exitos de gente con gustos parecidos (empuje colaborativo, D-20) */
    public static List<ScoredGame> recommend(
            List<Player> players, List<Candidate> candidates, RecommendationFilters filters, int count, SocialProof proof) {
        return recommend(players, candidates, filters, count, proof, GameEmbeddings.NONE);
    }

    /** @param embeddings vectores de los juegos (D-29); vacios = el puntaje de antes, solo con tags y generos */
    public static List<ScoredGame> recommend(List<Player> players, List<Candidate> candidates,
            RecommendationFilters filters, int count, SocialProof proof, GameEmbeddings embeddings) {
        return recommend(players, candidates, filters, count, proof, embeddings, EmbeddingTaste::of);
    }

    /** @param tastes de donde sale el gusto con embeddings de cada persona: nuevo, o el guardado en {@link TasteCache} */
    static List<ScoredGame> recommend(List<Player> players, List<Candidate> candidates, RecommendationFilters filters,
            int count, SocialProof proof, GameEmbeddings embeddings,
            java.util.function.BiFunction<Player, GameEmbeddings, EmbeddingTaste> tastes) {
        return recommend(players, candidates, filters, count, proof, embeddings, tastes, TagRarity.UNIFORM);
    }

    /** @param rarity en cuantos juegos del catalogo esta cada tag: para que los motivos no nombren tags genericos (D-42) */
    static List<ScoredGame> recommend(List<Player> players, List<Candidate> candidates, RecommendationFilters filters,
            int count, SocialProof proof, GameEmbeddings embeddings,
            java.util.function.BiFunction<Player, GameEmbeddings, EmbeddingTaste> tastes, TagRarity rarity) {
        if (players.isEmpty()) {
            throw new IllegalArgumentException("Hace falta al menos un jugador");
        }
        boolean group = players.size() > 1;
        Scoring scoring = Scoring.of(players, embeddings, tastes).withRarity(rarity);
        List<ScoredGame> pool = new ArrayList<>();
        for (Candidate c : candidates) {
            if (eligible(players, c, filters, group)) {
                pool.add(score(players, c, proof, scoring, false));
            }
        }
        pool.sort(BEST_FIRST);
        // Los motivos ("Parecido a ...") comparan el juego con cada juego jugado: armarlos para los ~3000 candidatos
        // costaba cientos de ms con bibliotecas grandes (D-39). Se arman solo para los elegidos, con la misma cuenta.
        return pickDiverse(pool, count).stream().map(s -> score(players, s.game(), proof, scoring, true)).toList();
    }

    static final Comparator<ScoredGame> BEST_FIRST = Comparator
            .comparingDouble(ScoredGame::score).reversed()
            .thenComparing(s -> -s.game().quality())
            .thenComparingLong(s -> s.game().gameId());

    static boolean eligible(List<Player> players, Candidate c, RecommendationFilters filters, boolean group) {
        if (!CandidateFilter.isPlayable(c, group) || !matchesMode(c, filters.mode())) {
            return false;
        }
        if (!filters.styles().isEmpty() && filters.styles().stream().noneMatch(c.styles()::contains)) {
            return false;
        }
        if (filters.runsOnly() && players.stream().anyMatch(p -> HardwareFit.check(p.hardware(), c.specs()).fit() == HardwareFit.Fit.NO)) {
            return false;
        }
        RecommendationFilters.Ownership ownership = filters.ownership();
        boolean someoneOwnsIt = false;
        for (Player p : players) {
            // Si dijo que le gusta, ya lo conoce: no es nuevo para el (D-50).
            if (ownership == RecommendationFilters.Ownership.NEW && p.favorites().containsKey(c.gameId())) {
                return false;
            }
            OwnedGameStats own = p.library().get(c.gameId());
            if (own != null) {
                someoneOwnsIt = true;
                // "Nuevos": en grupo, que nadie le haya dedicado mas de 2 horas; solo, que no lo tengas (lo que casi
                // no jugaste aparece en "Ya los tengo"). Pedido de Gonza, 17 dic 2026.
                if (ownership == RecommendationFilters.Ownership.NEW && (!group || own.minutes() > NEW_GAME_MAX_MINUTES)) {
                    return false;
                }
            } else if (ownership == RecommendationFilters.Ownership.ALL_OWN || !affordable(c, filters)) {
                return false;
            }
        }
        if (ownership != RecommendationFilters.Ownership.NEW) {
            return someoneOwnsIt;
        }
        return someoneOwnsIt || (c.totalReviews() >= MIN_REVIEWS_FOR_UNOWNED && c.quality() >= MIN_QUALITY_FOR_UNOWNED);
    }

    /** Para quien no lo tiene: gratis, o con precio conocido dentro del presupuesto. */
    static boolean affordable(Candidate c, RecommendationFilters f) {
        if (c.free()) {
            return true;
        }
        if (f.freeOnly() || c.priceUsdCents() == null) {
            // Sin precio conocido no se puede comprar (o todavia no lo sabemos): no se recomienda.
            return false;
        }
        return f.maxPriceArs() == null || (c.priceArs() != null && c.priceArs() <= f.maxPriceArs());
    }

    static boolean matchesMode(Candidate c, RecommendationFilters.Mode mode) {
        return switch (mode) {
            case ANY -> true;
            case COOP -> c.modes().coopOnline();
            case PVP -> c.modes().pvpOnline() || (c.modes().pvp() && !c.modes().pvpLocal());
        };
    }

    static ScoredGame score(List<Player> players, Candidate c) {
        return score(players, c, SocialProof.NONE);
    }

    static ScoredGame score(List<Player> players, Candidate c, SocialProof proof) {
        return score(players, c, proof, Scoring.of(players, GameEmbeddings.NONE));
    }

    /**
     * Lo que se calcula una vez por pedido y no por juego: el gusto de cada persona con embeddings.
     *
     * @param tastes null si no hay embeddings; entonces se usa el puntaje de antes
     * @param rarity  solo para los motivos (D-42): no cambia el puntaje
     */
    record Scoring(java.util.Map<Long, EmbeddingTaste> tastes, GameEmbeddings embeddings, TagRarity rarity) {

        Scoring(java.util.Map<Long, EmbeddingTaste> tastes, GameEmbeddings embeddings) {
            this(tastes, embeddings, TagRarity.UNIFORM);
        }

        Scoring withRarity(TagRarity r) {
            return new Scoring(tastes, embeddings, r);
        }

        static Scoring of(List<Player> players, GameEmbeddings embeddings) {
            return of(players, embeddings, EmbeddingTaste::of);
        }

        static Scoring of(List<Player> players, GameEmbeddings embeddings,
                java.util.function.BiFunction<Player, GameEmbeddings, EmbeddingTaste> source) {
            if (embeddings.isEmpty()) {
                return new Scoring(null, embeddings);
            }
            java.util.Map<Long, EmbeddingTaste> tastes = new java.util.HashMap<>();
            players.forEach(p -> tastes.put(p.userId(), source.apply(p, embeddings)));
            return new Scoring(tastes, embeddings);
        }

        boolean withEmbeddings() {
            return tastes != null;
        }
    }

    /**
     * El puntaje de ordenar para una persona sola (sin empuje colaborativo): la formula de produccion, para que la
     * evaluacion offline mida exactamente lo que hace el motor.
     */
    static double soloScore(Player p, Candidate c, Scoring scoring) {
        double affinity = tasteAffinity(p, c, scoring);
        return rankScore(affinity, c, scoring);
    }

    private static double rankScore(double groupAffinity, Candidate c, Scoring scoring) {
        if (!scoring.withEmbeddings()) {
            return AFFINITY_SHARE * groupAffinity + QUALITY_SHARE * c.quality();
        }
        return (1 - POPULARITY_SHARE) * groupAffinity + POPULARITY_SHARE * popularity(c);
    }

    /** Que tan conocido es el juego, de 0 a 1 (logaritmo de sus reseñas). */
    static double popularity(Candidate c) {
        return Math.min(1.0, Math.log1p(c.totalReviews()) / Math.log1p(POPULARITY_REF_REVIEWS));
    }

    /** Cuanto encaja con el gusto de la persona, de 0 a 1: la parte del gusto, sin la popularidad. */
    static double tasteAffinity(Player p, Candidate c, Scoring scoring) {
        if (!scoring.withEmbeddings()) {
            return affinity(p, c);
        }
        double tags = TagVector.cosine(p.taste().tagWeights(), c.tags().weights());
        double emb = scoring.tastes().get(p.userId()).affinity(c.gameId(), scoring.embeddings().get(c.gameId()));
        return (1 - EMBEDDING_SHARE) * tags + EMBEDDING_SHARE * emb;
    }

    static ScoredGame score(List<Player> players, Candidate c, SocialProof proof, Scoring scoring) {
        return score(players, c, proof, scoring, true);
    }

    /** @param withReasons false para solo ordenar: el puntaje es el mismo, sin los motivos (que son lo caro) */
    private static ScoredGame score(List<Player> players, Candidate c, SocialProof proof, Scoring scoring,
            boolean withReasons) {
        Map<Long, Double> perPlayer = new LinkedHashMap<>();
        for (Player p : players) {
            perPlayer.put(p.userId(), tasteAffinity(p, c, scoring));
        }
        double mean = perPlayer.values().stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double min = perPlayer.values().stream().mapToDouble(Double::doubleValue).min().orElse(0);
        double groupAffinity = players.size() == 1 ? mean : 0.5 * mean + 0.5 * min;
        double score = rankScore(groupAffinity, c, scoring);

        // Empuje colaborativo (D-20): por cada integrante, si suficientes personas parecidas lo amaron, suma un poco,
        // nunca mas que el tope ni que la mitad de su propia afinidad (un juego que no es para el no salta solo).
        Set<Long> members = new HashSet<>();
        players.forEach(p -> members.add(p.userId()));
        Set<Long> lovedBy = new HashSet<>();
        double boost = 0;
        for (Player p : players) {
            SocialProof.Evidence ev = proof.evidence(p, c.gameId(), members);
            if (ev.people().size() >= proof.settings().minPeople()) {
                boost += Math.min(proof.settings().maxBoost(), 0.5 * perPlayer.get(p.userId())) * ev.meanSimilarity();
                lovedBy.addAll(ev.people());
            }
        }
        score += boost / players.size();
        if (!withReasons) {
            return new ScoredGame(c, score, perPlayer, List.of(), Map.of());
        }
        Map<Long, HardwareFit> fits = new LinkedHashMap<>();
        for (Player p : players) {
            fits.put(p.userId(), HardwareFit.check(p.hardware(), c.specs()));
        }
        List<String> reasons = new ArrayList<>(Reasons.build(players, c, perPlayer, fits, scoring.embeddings(), scoring.rarity()));
        if (!lovedBy.isEmpty()) {
            // Sin nombres: solo cuantas personas (D-20).
            reasons.add(Math.min(2, reasons.size()), "A " + lovedBy.size() + " jugadores con gustos parecidos a "
                    + (players.size() > 1 ? "los de ustedes" : "los tuyos") + " les encantó");
        }
        return new ScoredGame(c, score, perPlayer, List.copyOf(reasons), fits);
    }

    /**
     * Cuanto encaja el juego con lo que juega esta persona, de 0 a 1.
     *
     * <p>Todos los juegos de una misma persona se miden en la misma escala: si su perfil tiene tags, un juego sin
     * tags (todavia sin cargar) suma 0 en la parte de tags en vez de medirse solo por generos. Si no, un genero
     * amplio como "Action" le daria afinidad 1 y le ganaria a juegos que si se parecen a lo que juega.
     * Solo cuando la persona no tiene ningun tag se usan los generos solos, para todos por igual.
     */
    static double affinity(Player p, Candidate c) {
        double genres = c.genres().stream().mapToDouble(p.taste()::genreWeight).average().orElse(0);
        if (p.taste().tagWeights().isEmpty()) {
            return genres;
        }
        return TAG_WEIGHT * TagVector.cosine(p.taste().tagWeights(), c.tags().weights()) + GENRE_WEIGHT * genres;
    }

    /**
     * Elige de a uno el que mas vale, restando cuanto se parece al mas parecido de los ya elegidos. Cada candidato
     * lleva su parecido maximo con los elegidos y se actualiza solo contra el ultimo: antes se recalculaba contra todos
     * en cada vuelta, y para la lista larga (48) eran millones de comparaciones, ~2 s (medido el 18 dic 2026). El
     * resultado es el mismo: el maximo no depende del orden, y se recorre en el mismo orden que antes.
     */
    static List<ScoredGame> pickDiverse(List<ScoredGame> pool, int count) {
        int n = pool.size();
        boolean[] taken = new boolean[n];
        double[] maxOverlap = new double[n];
        java.util.Arrays.fill(maxOverlap, Double.NEGATIVE_INFINITY);
        List<ScoredGame> picked = new ArrayList<>();
        while (picked.size() < count && picked.size() < n) {
            int best = -1;
            double bestValue = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < n; i++) {
                if (taken[i]) {
                    continue;
                }
                double overlap = picked.isEmpty() ? 0 : maxOverlap[i];
                double value = pool.get(i).score() - DIVERSITY_PENALTY * overlap;
                if (value > bestValue) {
                    bestValue = value;
                    best = i;
                }
            }
            if (best < 0) {
                // Ninguno con un valor comparable (no deberia pasar): el primero que queda, en vez de romper.
                best = firstNotTaken(taken);
            }
            taken[best] = true;
            ScoredGame chosen = pool.get(best);
            picked.add(chosen);
            for (int i = 0; i < n; i++) {
                if (!taken[i]) {
                    maxOverlap[i] = Math.max(maxOverlap[i], overlap(chosen.game(), pool.get(i).game()));
                }
            }
        }
        return picked;
    }

    /** Que tan parecidos son dos juegos: por tags si los hay, si no por generos (Jaccard). */
    private static int firstNotTaken(boolean[] taken) {
        for (int i = 0; i < taken.length; i++) {
            if (!taken[i]) {
                return i;
            }
        }
        throw new IllegalStateException("No queda ninguno");
    }

    static double overlap(Candidate a, Candidate b) {
        if (!a.tags().isEmpty() && !b.tags().isEmpty()) {
            return a.tags().cosine(b.tags());
        }
        return jaccard(a.genres(), b.genres());
    }

    static double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() && b.isEmpty()) {
            return 0;
        }
        Set<String> intersection = new HashSet<>(a);
        intersection.retainAll(b);
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        return (double) intersection.size() / union.size();
    }
}
