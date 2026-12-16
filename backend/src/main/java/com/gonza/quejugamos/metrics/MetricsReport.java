package com.gonza.quejugamos.metrics;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * La metrica principal (D-19): de los juegos que alguien abrio o eligio, que porcentaje llego a mas de 2 horas en
 * los 14 dias siguientes. El porcentaje sale solo de los casos cerrados (logrados + no llegados); los pendientes se
 * muestran aparte para que al principio no parezca un fracaso.
 */
public record MetricsReport(
        int windowDays,
        int thresholdMinutes,
        Tally overall,
        Tally opened,
        Tally chosen,
        GroupTally groups,
        List<Week> weeks,
        List<Recent> recent,
        FeedbackTally feedback,
        InviteTally invites) {

    public static final int WINDOW_DAYS = 14;
    public static final int THRESHOLD_MINUTES = 120;
    static final int RECENT = 30;

    public enum Status {
        REACHED, NOT_REACHED, PENDING
    }

    /** @param rate logrados / cerrados; null si todavia no hay ningun caso cerrado */
    public record Tally(int reached, int notReached, int pending, Double rate) {
        static Tally of(List<Status> statuses) {
            int r = (int) statuses.stream().filter(s -> s == Status.REACHED).count();
            int n = (int) statuses.stream().filter(s -> s == Status.NOT_REACHED).count();
            int p = statuses.size() - r - n;
            return new Tally(r, n, p, r + n == 0 ? null : r / (double) (r + n));
        }
    }

    /** Juegos elegidos en grupo en los que llego a 2 horas al menos la mitad del grupo. */
    public record GroupTally(int succeeded, int failed, int pending, Double rate) {
    }

    /** Casos cerrados por semana en que se eligieron (lunes). */
    public record Week(LocalDate weekStart, int reached, int notReached) {
    }

    public record Recent(String userName, String gameName, String kind, Instant acceptedAt, int minutesNow, Status status) {
    }

    /**
     * Las respuestas de "¿Les gustó?" (D-26).
     *
     * @param reasons  por que no llegaron, de mas a menos respondido (sin "Prefiero no responder")
     * @param declined cuantos prefirieron no decir por que no llegaron
     */
    public record FeedbackTally(int loved, int ok, int notForMe, List<Reason> reasons, int declined) {

        public record Reason(Feedback.Answer answer, int count) {
        }

        static FeedbackTally of(List<Feedback.Answer> answers) {
            Map<Feedback.Answer, Integer> counts = new java.util.EnumMap<>(Feedback.Answer.class);
            answers.forEach(a -> counts.merge(a, 1, Integer::sum));
            List<Reason> reasons = counts.entrySet().stream()
                    .filter(e -> e.getKey().question() == Feedback.Question.WHY_NOT && e.getKey() != Feedback.Answer.DECLINED)
                    .map(e -> new Reason(e.getKey(), e.getValue()))
                    .sorted(Comparator.comparingInt(Reason::count).reversed().thenComparing(Reason::answer))
                    .toList();
            return new FeedbackTally(counts.getOrDefault(Feedback.Answer.LOVED, 0), counts.getOrDefault(Feedback.Answer.OK, 0),
                    counts.getOrDefault(Feedback.Answer.NOT_FOR_ME, 0), reasons,
                    counts.getOrDefault(Feedback.Answer.DECLINED, 0));
        }
    }

    /**
     * Invitaciones (D-27). Solo cuenta; todavia no hay ningun beneficio atado.
     *
     * @param joinsByInvite entradas a una sala por un link o una invitacion (con quien invito anotado)
     * @param broughtIn     cuentas nuevas que llegaron por un link o una invitacion de alguien
     * @param sent          invitaciones mandadas desde la app
     * @param accepted      de esas, aceptadas
     * @param declined      de esas, rechazadas
     * @param topInviters   quienes mas gente trajeron (hasta 5)
     */
    public record InviteTally(int joinsByInvite, int broughtIn, int sent, int accepted, int declined, List<Inviter> topInviters) {

        public static final InviteTally EMPTY = new InviteTally(0, 0, 0, 0, 0, List.of());

        public record Inviter(String displayName, int broughtIn, int joins) {
        }
    }

    /** El mismo reporte con las invitaciones contadas. */
    public MetricsReport withInvites(InviteTally tally) {
        return new MetricsReport(windowDays, thresholdMinutes, overall, opened, chosen, groups, weeks, recent, feedback, tally);
    }

    public static Status status(MetricCase c, Instant now) {
        if (c.reachedOn() != null) {
            return Status.REACHED;
        }
        return now.isAfter(c.acceptedAt().plus(Duration.ofDays(WINDOW_DAYS))) ? Status.NOT_REACHED : Status.PENDING;
    }

    public static MetricsReport of(List<MetricCase> cases, Clock clock) {
        return of(cases, List.of(), clock);
    }

    public static MetricsReport of(List<MetricCase> cases, List<Feedback.Answer> answers, Clock clock) {
        Instant now = clock.instant();
        Map<MetricCase, Status> status = new LinkedHashMap<>();
        cases.forEach(c -> status.put(c, status(c, now)));

        Tally overall = Tally.of(List.copyOf(status.values()));
        Tally opened = Tally.of(status.entrySet().stream().filter(e -> !e.getKey().chosen()).map(Map.Entry::getValue).toList());
        Tally chosen = Tally.of(status.entrySet().stream().filter(e -> e.getKey().chosen()).map(Map.Entry::getValue).toList());

        // Grupo: por recomendacion y juego elegido; alcanza con que llegue al menos la mitad.
        Map<String, List<Status>> byChoice = new LinkedHashMap<>();
        status.forEach((c, s) -> {
            if (c.groupRecommendationId() != null) {
                byChoice.computeIfAbsent(c.groupRecommendationId() + ":" + c.gameId(), k -> new ArrayList<>()).add(s);
            }
        });
        int ok = 0;
        int failed = 0;
        int pending = 0;
        for (List<Status> members : byChoice.values()) {
            long reached = members.stream().filter(s -> s == Status.REACHED).count();
            long open = members.stream().filter(s -> s == Status.PENDING).count();
            int needed = (members.size() + 1) / 2;
            if (reached >= needed) {
                ok++;
            } else if (reached + open >= needed) {
                pending++;
            } else {
                failed++;
            }
        }
        GroupTally groups = new GroupTally(ok, failed, pending, ok + failed == 0 ? null : ok / (double) (ok + failed));

        Map<LocalDate, int[]> weekly = new TreeMap<>();
        status.forEach((c, s) -> {
            if (s == Status.PENDING) {
                return;
            }
            LocalDate monday = c.acceptedAt().atZone(ZoneOffset.UTC).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            int[] t = weekly.computeIfAbsent(monday, k -> new int[2]);
            t[s == Status.REACHED ? 0 : 1]++;
        });
        List<Week> weeks = weekly.entrySet().stream().map(e -> new Week(e.getKey(), e.getValue()[0], e.getValue()[1])).toList();

        List<Recent> recent = status.entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<MetricCase, Status> e) -> e.getKey().acceptedAt()).reversed())
                .limit(RECENT)
                .map(e -> new Recent(e.getKey().userName(), e.getKey().gameName(), e.getKey().chosen() ? "CHOSEN" : "OPENED",
                        e.getKey().acceptedAt(), e.getKey().minutesNow(), e.getValue()))
                .toList();

        return new MetricsReport(WINDOW_DAYS, THRESHOLD_MINUTES, overall, opened, chosen, groups, weeks, recent,
                FeedbackTally.of(answers), InviteTally.EMPTY);
    }
}
