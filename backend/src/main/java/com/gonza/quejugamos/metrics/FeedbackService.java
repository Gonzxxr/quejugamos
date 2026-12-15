package com.gonza.quejugamos.metrics;

import com.gonza.quejugamos.common.BadRequestException;
import com.gonza.quejugamos.common.NotFoundException;
import com.gonza.quejugamos.metrics.Feedback.Answer;
import com.gonza.quejugamos.metrics.Feedback.Pending;
import com.gonza.quejugamos.metrics.Feedback.Question;
import com.gonza.quejugamos.metrics.MetricsReport.Status;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "¿Les gustó?" (D-26). Se pregunta una vez por caso de la metrica, cuando se cierra: si llego a las 2 horas, si le
 * gusto; si pasaron los 14 dias sin llegar, que paso (y puede no responder). "Ahora no" la esconde unos dias.
 */
@Service
public class FeedbackService {

    /** Cuanto esconde "Ahora no". */
    static final Duration SNOOZE = Duration.ofDays(3);
    /** Despues de posponerla tantas veces, no se pregunta mas por ese juego. */
    static final int MAX_SNOOZES = 2;
    /** Casos cerrados hace mas que esto ya no se preguntan: nadie se acuerda de un juego de hace meses. */
    static final Duration ASK_WITHIN = Duration.ofDays(30);

    private final JdbcClient jdbc;
    private final MetricsService metrics;
    private final Clock clock;

    public FeedbackService(JdbcClient jdbc, MetricsService metrics, Clock clock) {
        this.jdbc = jdbc;
        this.metrics = metrics;
        this.clock = clock;
    }

    private record State(boolean answered, int snoozes, Instant snoozedUntil) {
    }

    private record Closed(MetricCase c, Question question, Instant closedAt) {
    }

    /** La pregunta para mostrar ahora, si hay: la del caso que se cerro mas recientemente. */
    @Transactional(readOnly = true)
    public Optional<Pending> pending(long userId) {
        Instant now = clock.instant();
        Map<Long, State> states = states(userId);
        return metrics.cases(userId).stream()
                .map(c -> closed(c, now))
                .flatMap(Optional::stream)
                .filter(cl -> !cl.closedAt().isBefore(now.minus(ASK_WITHIN)))
                .filter(cl -> {
                    State s = states.get(cl.c().gameId());
                    return s == null || (!s.answered() && s.snoozes() < MAX_SNOOZES
                            && (s.snoozedUntil() == null || !s.snoozedUntil().isAfter(now)));
                })
                .max(Comparator.comparing(Closed::closedAt))
                .map(cl -> new Pending(cl.c().gameId(), cl.c().gameName(), cover(cl.c().gameId()), cl.question(),
                        cl.c().minutesNow()));
    }

    /** Guarda la respuesta; si ya habia una, la reemplaza. Tiene que corresponder a la pregunta de ese caso. */
    @Transactional
    public void answer(long userId, long gameId, Answer answer) {
        Closed closed = closedCase(userId, gameId);
        if (answer.question() != closed.question()) {
            throw new BadRequestException("Esa respuesta no corresponde a la pregunta de ese juego");
        }
        jdbc.sql("""
                INSERT INTO game_feedback (user_id, game_id, answer, answered_at) VALUES (:u, :g, :a, :now)
                ON CONFLICT (user_id, game_id) DO UPDATE SET answer = EXCLUDED.answer, answered_at = EXCLUDED.answered_at
                """)
                .param("u", userId).param("g", gameId).param("a", answer.name())
                .param("now", Timestamp.from(clock.instant()))
                .update();
    }

    /** "Ahora no": la esconde unos dias; a la segunda vez, no se pregunta mas. */
    @Transactional
    public void snooze(long userId, long gameId) {
        closedCase(userId, gameId);
        jdbc.sql("""
                INSERT INTO game_feedback (user_id, game_id, snoozes, snoozed_until) VALUES (:u, :g, 1, :until)
                ON CONFLICT (user_id, game_id) DO UPDATE SET snoozes = game_feedback.snoozes + 1,
                                                             snoozed_until = EXCLUDED.snoozed_until
                """)
                .param("u", userId).param("g", gameId)
                .param("until", Timestamp.from(clock.instant().plus(SNOOZE)))
                .update();
    }

    /** El caso cerrado de esa persona y ese juego. 404 si no existe; 400 si todavia esta en curso. */
    private Closed closedCase(long userId, long gameId) {
        MetricCase c = metrics.cases(userId).stream().filter(x -> x.gameId() == gameId).findFirst()
                .orElseThrow(() -> new NotFoundException("Juego elegido", gameId));
        return closed(c, clock.instant())
                .orElseThrow(() -> new BadRequestException("Todavía no se puede responder por ese juego"));
    }

    private static Optional<Closed> closed(MetricCase c, Instant now) {
        Status status = MetricsReport.status(c, now);
        return switch (status) {
            case REACHED -> Optional.of(new Closed(c, Question.LIKED, startOf(c.reachedOn())));
            case NOT_REACHED -> Optional.of(new Closed(c, Question.WHY_NOT,
                    c.acceptedAt().plus(Duration.ofDays(MetricsReport.WINDOW_DAYS))));
            case PENDING -> Optional.empty();
        };
    }

    private static Instant startOf(LocalDate day) {
        return day.atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    private Map<Long, State> states(long userId) {
        Map<Long, State> out = new HashMap<>();
        jdbc.sql("SELECT game_id, answer, snoozes, snoozed_until FROM game_feedback WHERE user_id = :u")
                .param("u", userId)
                .query(rs -> {
                    Timestamp until = rs.getTimestamp("snoozed_until");
                    out.put(rs.getLong("game_id"), new State(rs.getString("answer") != null, rs.getInt("snoozes"),
                            until == null ? null : until.toInstant()));
                });
        return out;
    }

    private String cover(long gameId) {
        return jdbc.sql("SELECT cover_url FROM game WHERE id = :g").param("g", gameId).query(String.class).optional().orElse(null);
    }
}
