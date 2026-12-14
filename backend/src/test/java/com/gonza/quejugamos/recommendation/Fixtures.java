package com.gonza.quejugamos.recommendation;

import com.gonza.quejugamos.catalog.GameModes;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Juegos y jugadores armados a mano para probar el motor. */
final class Fixtures {

    static final GameModes SINGLE = new GameModes(true, false, false, false, false, false, false, false);
    static final GameModes MULTI = new GameModes(false, true, false, false, false, false, false, false);
    static final GameModes COOP_ONLINE = new GameModes(true, true, true, true, false, false, false, false);
    static final GameModes PVP_ONLINE = new GameModes(false, true, false, false, false, true, true, false);
    static final GameModes COUCH_COOP = new GameModes(true, true, true, false, true, false, false, false);

    private Fixtures() {
    }

    /** Tags de mas a menos votados: el primero 1000 votos, el segundo 800, etc. */
    static TagVector tags(String... names) {
        Map<String, Integer> votes = new LinkedHashMap<>();
        for (int i = 0; i < names.length; i++) {
            votes.put(names[i], 1000 - i * 200);
        }
        return TagVector.fromVotes(votes);
    }

    /** Juego pago bien valorado (10.000 resenas, 95% positivas), US$ 10, que en pesos son 20.000. */
    static Candidate game(long id, String name, GameModes modes, TagVector tags, String... genres) {
        return new Candidate(id, name, false, null, null, Set.of(genres), tags, modes, 1000, 0, 20_000L, 9500, 500);
    }

    static Candidate free(long id, String name, GameModes modes, TagVector tags, String... genres) {
        return new Candidate(id, name, true, null, null, Set.of(genres), tags, modes, null, null, null, 9500, 500);
    }

    static Candidate priced(Candidate c, int usdCents, Long ars, int discount) {
        return new Candidate(c.gameId(), c.name(), c.free(), c.coverUrl(), c.metacriticScore(), c.genres(), c.tags(),
                c.modes(), usdCents, discount, ars, c.positiveReviews(), c.negativeReviews());
    }

    static Candidate reviews(Candidate c, int positive, int negative) {
        return new Candidate(c.gameId(), c.name(), c.free(), c.coverUrl(), c.metacriticScore(), c.genres(), c.tags(),
                c.modes(), c.priceUsdCents(), c.discountPercent(), c.priceArs(), positive, negative);
    }

    /** El mismo juego con estos requisitos minimos. */
    static Candidate needs(Candidate c, MinSpecs specs) {
        return c.withSpecs(specs);
    }

    static OwnedGameStats played(Candidate c, int hours) {
        return new OwnedGameStats(c.gameId(), c.name(), c.genres(), c.tags(), hours * 60, 0);
    }

    static OwnedGameStats playedRecently(Candidate c, int hours) {
        return new OwnedGameStats(c.gameId(), c.name(), c.genres(), c.tags(), hours * 60, 120);
    }

    static OwnedGameStats playedMinutes(Candidate c, int minutes) {
        return new OwnedGameStats(c.gameId(), c.name(), c.genres(), c.tags(), minutes, 0);
    }

    static Player player(long id, String name, OwnedGameStats... games) {
        Map<Long, OwnedGameStats> library = new HashMap<>();
        for (OwnedGameStats g : games) {
            library.put(g.gameId(), g);
        }
        return Player.of(id, name, library);
    }
}
