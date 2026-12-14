package com.gonza.quejugamos.recommendation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Arma las razones de una recomendacion, en el tono de la app. Las decide el motor con reglas, no un LLM. */
final class Reasons {

    private static final int MAX_PLAYERS_MENTIONED = 2;

    private Reasons() {
    }

    static List<String> build(List<Player> players, Candidate c, Map<Long, Double> perPlayer) {
        boolean group = players.size() > 1;
        List<String> reasons = new ArrayList<>();

        ownership(players, c, group, reasons);
        if (group) {
            modes(c, reasons);
        }
        history(players, c, group, reasons);
        genres(players, c, group, reasons);
        if (group) {
            warnings(players, perPlayer, reasons);
        }
        return reasons;
    }

    private static void ownership(List<Player> players, Candidate c, boolean group, List<String> out) {
        List<Player> missing = players.stream().filter(p -> !p.owns(c.gameId())).toList();
        if (!group) {
            out.add(missing.isEmpty() ? "Ya está en tu biblioteca" : "Gratis, todavía no lo tenés");
            return;
        }
        if (missing.isEmpty()) {
            out.add("Lo tienen todos");
        } else {
            out.add("Gratis: " + names(missing) + (missing.size() == 1 ? " lo puede bajar" : " lo pueden bajar"));
        }
    }

    private static void modes(Candidate c, List<String> out) {
        if (c.modes().coopOnline()) {
            out.add("Cooperativo online");
        } else if (c.modes().pvpOnline()) {
            out.add("PvP online");
        } else {
            out.add("Multijugador");
        }
        if (c.modes().coopOnline() && c.modes().pvpOnline()) {
            out.add("También tiene PvP online");
        }
    }

    private static void history(List<Player> players, Candidate c, boolean group, List<String> out) {
        List<Player> played = players.stream()
                .filter(p -> p.owns(c.gameId()) && p.library().get(c.gameId()).minutes() >= 60)
                .sorted(Comparator.comparingInt((Player p) -> p.library().get(c.gameId()).minutes()).reversed())
                .limit(MAX_PLAYERS_MENTIONED)
                .toList();
        for (Player p : played) {
            String hours = hours(p.library().get(c.gameId()).minutes());
            out.add(group ? p.displayName() + " le dedicó " + hours : "Le dedicaste " + hours);
        }
        List<Player> recent = players.stream()
                .filter(p -> p.owns(c.gameId()) && p.library().get(c.gameId()).minutesLastTwoWeeks() > 0)
                .toList();
        if (!recent.isEmpty()) {
            out.add(group
                    ? names(recent) + (recent.size() == 1 ? " lo jugó" : " lo jugaron") + " en las últimas dos semanas"
                    : "Lo jugaste en las últimas dos semanas");
        }
    }

    private static void genres(List<Player> players, Candidate c, boolean group, List<String> out) {
        List<String> favourites = c.genres().stream()
                .filter(g -> averageWeight(players, g) >= RecommendationEngine.FAVOURITE_GENRE_WEIGHT)
                .sorted(Comparator.comparingDouble((String g) -> averageWeight(players, g)).reversed()
                        .thenComparing(Comparator.naturalOrder()))
                .limit(3)
                .toList();
        if (!favourites.isEmpty()) {
            out.add((group ? "Coincide con lo que más juegan: " : "Coincide con lo que más jugás: ") + String.join(", ", favourites));
        }
    }

    private static void warnings(List<Player> players, Map<Long, Double> perPlayer, List<String> out) {
        List<Player> unconvinced = players.stream()
                .filter(p -> perPlayer.get(p.userId()) < RecommendationEngine.LOW_PLAYER_SCORE)
                .toList();
        if (!unconvinced.isEmpty()) {
            out.add("Puede no convencer a " + names(unconvinced));
        }
    }

    private static double averageWeight(List<Player> players, String genre) {
        return players.stream().mapToDouble(p -> p.taste().weight(genre)).average().orElse(0);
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
        return h == 1 ? "1 hora" : String.format(Locale.ROOT, "%,d horas", h).replace(',', '.');
    }
}
