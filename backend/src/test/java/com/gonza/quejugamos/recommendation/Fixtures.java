package com.gonza.quejugamos.recommendation;

import com.gonza.quejugamos.catalog.GameModes;
import java.util.HashMap;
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

    static Candidate game(long id, String name, GameModes modes, String... genres) {
        return new Candidate(id, name, false, null, null, Set.of(genres), modes);
    }

    static Candidate freeGame(long id, String name, GameModes modes, String... genres) {
        return new Candidate(id, name, true, null, null, Set.of(genres), modes);
    }

    static OwnedGameStats owned(Candidate c, int hours) {
        return new OwnedGameStats(c.gameId(), c.genres(), hours * 60, 0);
    }

    static OwnedGameStats ownedRecently(Candidate c, int hours) {
        return new OwnedGameStats(c.gameId(), c.genres(), hours * 60, 120);
    }

    static Player player(long id, String name, OwnedGameStats... games) {
        Map<Long, OwnedGameStats> library = new HashMap<>();
        for (OwnedGameStats g : games) {
            library.put(g.gameId(), g);
        }
        return Player.of(id, name, library);
    }
}
