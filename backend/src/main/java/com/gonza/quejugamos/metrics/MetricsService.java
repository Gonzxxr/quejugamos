package com.gonza.quejugamos.metrics;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Arma los casos de la metrica desde las aceptaciones y el historial diario de horas (D-19). */
@Service
public class MetricsService {

    private final JdbcClient jdbc;
    private final Clock clock;

    public MetricsService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MetricsReport report() {
        return MetricsReport.of(cases(), answers(), clock).withInvites(invites());
    }

    /** Invitaciones (D-27): cuantas entradas y cuentas nuevas trajeron, y como les fue a las de la app. */
    MetricsReport.InviteTally invites() {
        int joins = jdbc.sql("SELECT count(*) FROM room_member WHERE invited_by IS NOT NULL").query(Integer.class).single();
        int broughtIn = jdbc.sql("SELECT count(*) FROM app_user WHERE referred_by IS NOT NULL").query(Integer.class).single();
        int[] live = jdbc.sql("""
                SELECT count(*), count(*) FILTER (WHERE status = 'ACCEPTED'), count(*) FILTER (WHERE status = 'DECLINED')
                FROM room_invite
                """).query((rs, i) -> new int[] {rs.getInt(1), rs.getInt(2), rs.getInt(3)}).single();
        List<MetricsReport.InviteTally.Inviter> top = jdbc.sql("""
                SELECT u.display_name,
                       (SELECT count(*) FROM app_user b WHERE b.referred_by = u.id) AS brought,
                       (SELECT count(*) FROM room_member m WHERE m.invited_by = u.id) AS joins
                FROM app_user u
                WHERE EXISTS (SELECT 1 FROM room_member m WHERE m.invited_by = u.id)
                ORDER BY brought DESC, joins DESC, lower(u.display_name)
                LIMIT 5
                """)
                .query((rs, i) -> new MetricsReport.InviteTally.Inviter(rs.getString(1), rs.getInt(2), rs.getInt(3)))
                .list();
        return new MetricsReport.InviteTally(joins, broughtIn, live[0], live[1], live[2], top);
    }

    /** Las respuestas de "¿Les gustó?" de todos (D-26). */
    List<Feedback.Answer> answers() {
        return jdbc.sql("SELECT answer FROM game_feedback WHERE answer IS NOT NULL")
                .query((rs, i) -> Feedback.Answer.valueOf(rs.getString("answer"))).list();
    }

    /**
     * Un caso por persona y juego, desde la primera vez que lo abrio o eligio. "Llego" = el primer dia, dentro de los
     * 14 siguientes, en que el historial muestra mas de 2 horas jugadas desde entonces (sin contar las que ya tenia).
     */
    List<MetricCase> cases() {
        return cases(null);
    }

    /** Los casos de una persona (para "¿Les gustó?", D-26), o de todos si userId es null. */
    List<MetricCase> cases(Long userId) {
        return jdbc.sql("""
                WITH firsts AS (
                    SELECT user_id, game_id, min(accepted_at) AS accepted_at, bool_or(kind = 'CHOSEN') AS chosen,
                           min(recommendation_id) FILTER (WHERE kind = 'CHOSEN') AS group_rec,
                           (array_agg(baseline_minutes ORDER BY accepted_at))[1] AS baseline
                    FROM game_acceptance
                    WHERE user_id = COALESCE(CAST(:user AS BIGINT), user_id)
                    GROUP BY user_id, game_id
                )
                SELECT f.user_id, u.display_name, f.game_id, g.name, f.accepted_at, f.chosen, f.group_rec,
                       GREATEST(COALESCE(e.playtime_minutes, 0) - f.baseline, 0) AS minutes_now,
                       (SELECT min(s.taken_on) FROM playtime_snapshot s
                        WHERE s.user_id = f.user_id AND s.game_id = f.game_id AND s.playtime_minutes - f.baseline > :threshold
                          AND s.taken_on >= (f.accepted_at AT TIME ZONE 'UTC')::date
                          AND s.taken_on <= ((f.accepted_at AT TIME ZONE 'UTC') + make_interval(days => :window))::date) AS reached_on
                FROM firsts f
                JOIN app_user u ON u.id = f.user_id
                JOIN game g ON g.id = f.game_id
                LEFT JOIN library_entry e ON e.user_id = f.user_id AND e.game_id = f.game_id
                ORDER BY f.accepted_at
                """)
                .param("user", userId)
                .param("threshold", MetricsReport.THRESHOLD_MINUTES)
                .param("window", MetricsReport.WINDOW_DAYS)
                .query((rs, i) -> {
                    Date reached = rs.getDate("reached_on");
                    Timestamp at = rs.getTimestamp("accepted_at");
                    return new MetricCase(rs.getLong("user_id"), rs.getString("display_name"), rs.getLong("game_id"),
                            rs.getString("name"), at.toInstant(), rs.getBoolean("chosen"),
                            reached == null ? null : reached.toLocalDate(), rs.getInt("minutes_now"),
                            rs.getObject("group_rec", Long.class));
                })
                .list();
    }

    /** Un exito: alguien eligio o abrio un juego desde la app y paso las 2 horas en los 14 dias siguientes. */
    public record Success(long userId, long gameId) {
    }

    /**
     * Los exitos mas recientes, para el empuje colaborativo (D-20). No cuentan los que la persona marco "No era para
     * mi" (D-26): los jugo, pero no le gustaron.
     */
    @Transactional(readOnly = true)
    public List<Success> recentSuccesses(int limit) {
        return jdbc.sql("""
                WITH firsts AS (
                    SELECT user_id, game_id, min(accepted_at) AS accepted_at,
                           (array_agg(baseline_minutes ORDER BY accepted_at))[1] AS baseline
                    FROM game_acceptance GROUP BY user_id, game_id
                )
                SELECT f.user_id, f.game_id FROM firsts f
                WHERE NOT EXISTS (SELECT 1 FROM game_feedback fb
                                  WHERE fb.user_id = f.user_id AND fb.game_id = f.game_id AND fb.answer = 'NOT_FOR_ME')
                  AND EXISTS (SELECT 1 FROM playtime_snapshot s
                              WHERE s.user_id = f.user_id AND s.game_id = f.game_id AND s.playtime_minutes - f.baseline > :threshold
                                AND s.taken_on >= (f.accepted_at AT TIME ZONE 'UTC')::date
                                AND s.taken_on <= ((f.accepted_at AT TIME ZONE 'UTC') + make_interval(days => :window))::date)
                ORDER BY f.accepted_at DESC
                LIMIT :limit
                """)
                .param("threshold", MetricsReport.THRESHOLD_MINUTES)
                .param("window", MetricsReport.WINDOW_DAYS)
                .param("limit", limit)
                .query((rs, i) -> new Success(rs.getLong("user_id"), rs.getLong("game_id")))
                .list();
    }

    /**
     * Cuentas de Steam de quienes tienen casos abiertos (dentro de la ventana, con un dia de margen) y no se
     * intentaron sincronizar en las ultimas 20 horas (con datos o con el perfil privado): el seguimiento diario
     * las sincroniza para ver si jugaron.
     */
    @Transactional(readOnly = true)
    public List<Long> accountsToFollowUp() {
        return jdbc.sql("""
                SELECT DISTINCT a.id FROM linked_account a
                JOIN game_acceptance g ON g.user_id = a.user_id
                WHERE a.provider = 'STEAM'
                  AND g.accepted_at > CAST(:now AS timestamptz) - make_interval(days => :window + 1)
                  AND (a.last_attempted_at IS NULL OR a.last_attempted_at < CAST(:now AS timestamptz) - interval '20 hours')
                ORDER BY a.id
                """)
                .param("now", Timestamp.from(clock.instant()))
                .param("window", MetricsReport.WINDOW_DAYS)
                .query(Long.class).list();
    }
}
